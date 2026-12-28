"""Test PDF page preservation, DOCX table text, UTF-8 loading and extraction failures."""

from io import BytesIO

import pytest
from docx import Document

from exceptions.document_exceptions import DocumentError
from knowledge_base.document_loader import load_document


def sample_pdf() -> bytes:
    """Build a tiny two-page public synthetic PDF with text on the second page."""
    payload = b"BT /F1 12 Tf 20 100 Td (Synthetic policy text.) Tj ET"
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Count 2 /Kids [3 0 R 4 0 R] >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Resources << /Font << /F1 5 0 R >> >> /Contents 6 0 R >>",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        b"<< /Length " + str(len(payload)).encode() + b" >>\nstream\n" + payload + b"\nendstream",
    ]
    pdf = bytearray(b"%PDF-1.4\n")
    offsets = [0]
    for index, body in enumerate(objects, 1):
        offsets.append(len(pdf))
        pdf.extend(f"{index} 0 obj\n".encode() + body + b"\nendobj\n")
    xref = len(pdf)
    pdf.extend(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
    for offset in offsets[1:]:
        pdf.extend(f"{offset:010d} 00000 n \n".encode())
    pdf.extend(f"trailer\n<< /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode())
    return bytes(pdf)


def test_pdf_keeps_original_page_number():
    pages = load_document(sample_pdf(), "pdf")
    assert len(pages) == 1
    assert pages[0].page == 2
    assert "Synthetic policy text." in pages[0].text


def test_docx_paragraphs_and_tables_preserve_text_order():
    document = Document()
    document.add_paragraph("First paragraph")
    table = document.add_table(rows=1, cols=2)
    table.cell(0, 0).text = "Leave"
    table.cell(0, 1).text = "24 days"
    document.add_paragraph("Last paragraph")
    buffer = BytesIO()
    document.save(buffer)
    page = load_document(buffer.getvalue(), "docx")[0]
    assert page.page == 0
    assert page.text.index("First paragraph") < page.text.index("Leave | 24 days") < page.text.index("Last paragraph")


@pytest.mark.parametrize("data", [b"    ", b"\xff", b"binary\x00text"])
def test_rejects_unextractable_text(data):
    with pytest.raises(DocumentError) as error:
        load_document(data, "txt")
    assert error.value.status == 422


def test_txt_preserves_unicode():
    assert load_document("Policy — 24 days".encode(), "txt")[0].text == "Policy — 24 days"


def test_rejects_corrupt_docx():
    with pytest.raises(DocumentError) as error:
        load_document(b"not a Word document", "docx")
    assert error.value.status == 422
