"""Extract text from PDF, DOCX and UTF-8 TXT uploads using native Python loaders.

Preserve PDF page boundaries for citations and use page zero for formats without
reliable page numbering. A file without extractable text cannot be indexed.
"""

from io import BytesIO
from zipfile import ZipFile

from docx import Document
from docx.table import Table
from pypdf import PdfReader

from exceptions.document_exceptions import DocumentError
from schemas.internal.document_chunk import SourcePage


def load_document(data: bytes, source_type: str) -> list[SourcePage]:
    """Dispatch to the supported loader and reject unreadable or empty documents."""
    try:
        if source_type == "pdf":
            # Keep each PDF page separate even if earlier pages have no text.
            reader = PdfReader(BytesIO(data))
            pages = [SourcePage(text=page.extract_text() or "", page=number) for number, page in enumerate(reader.pages, 1)]
        elif source_type == "docx":
            pages = [SourcePage(text=_load_docx(data), page=0)]
        elif source_type == "txt":
            pages = [SourcePage(text=_load_text(data), page=0)]
        else:
            raise DocumentError(415, "UNSUPPORTED_FILE_TYPE", "Only PDF, DOCX and TXT files are supported.")
    except DocumentError:
        raise
    except Exception as error:
        # Parser failures may expose raw content, so translate them to a generic domain error.
        raise DocumentError(422, "UNEXTRACTABLE_TEXT", "The document could not be read or parsed.") from error

    nonempty = [SourcePage(text=page.text.strip(), page=page.page) for page in pages if page.text.strip()]
    if not nonempty:
        raise DocumentError(422, "UNEXTRACTABLE_TEXT", "The document contains no extractable text.")
    return nonempty


def _load_docx(data: bytes) -> str:
    # Validate archive structure and bound expanded content before parsing Word XML.
    with ZipFile(BytesIO(data)) as archive:
        required = {"[Content_Types].xml", "word/document.xml"}
        if not required.issubset(archive.namelist()) or sum(item.file_size for item in archive.infolist()) > 100 * 1024 * 1024:
            raise DocumentError(422, "UNEXTRACTABLE_TEXT", "The DOCX document is invalid or too large when expanded.")

    # Preserve paragraphs and table text in the order in which they appear in the document.
    blocks = []
    for block in Document(BytesIO(data)).iter_inner_content():
        if isinstance(block, Table):
            blocks.extend(" | ".join(cell.text for cell in row.cells) for row in block.rows)
        else:
            blocks.append(block.text)
    return "\n\n".join(blocks)


def _load_text(data: bytes) -> str:
    # Decode strict UTF-8 (allowing a BOM) and reject binary control characters.
    text = data.decode("utf-8-sig", errors="strict")
    if any((ord(character) < 32 and character not in "\t\n\r\f") or 127 <= ord(character) <= 159 for character in text):
        raise DocumentError(422, "UNEXTRACTABLE_TEXT", "TXT files must contain valid UTF-8 plain text.")
    return text
