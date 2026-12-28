"""Validate and normalize internal upload data before document parsing or indexing."""

import re
from pathlib import PurePath

from exceptions.document_exceptions import DocumentError

MAX_DOCUMENT_BYTES = 10 * 1024 * 1024
MIME_TYPES = {
    "pdf": "application/pdf",
    "docx": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "txt": "text/plain",
}


def validate_file(filename: str, content_type: str | None, data: bytes) -> tuple[str, str]:
    """Return a sanitized filename and supported extension or raise a safe error."""
    if not data:
        raise DocumentError(400, "INVALID_FILE", "The file must not be empty.")
    if len(data) > MAX_DOCUMENT_BYTES:
        raise DocumentError(413, "FILE_TOO_LARGE", "The file must be at most 10 MB.")

    # Mirror Spring Boot's filename sanitization and never use it as a filesystem path.
    name = re.sub(r'[\x00-\x1f\x7f<>:"|?*]', "_", filename.replace("\\", "/").rsplit("/", 1)[-1]).strip()
    extension = PurePath(name).suffix.removeprefix(".").lower()
    if not name or len(name) > 255 or not extension:
        raise DocumentError(400, "INVALID_FILE", "A valid filename and extension are required.")
    if extension not in MIME_TYPES:
        raise DocumentError(415, "UNSUPPORTED_FILE_TYPE", "Only PDF, DOCX and TXT files are supported.")

    # Permit generic multipart media types but reject contradictory declarations.
    declared = (content_type or "").split(";", 1)[0].strip().lower()
    allowed = {"", "application/octet-stream", MIME_TYPES[extension]}
    if extension == "docx":
        allowed.add("application/zip")
    if declared not in allowed:
        raise DocumentError(415, "UNSUPPORTED_FILE_TYPE", "File content type does not match its extension.")
    if extension == "pdf" and not data.startswith(b"%PDF-"):
        raise DocumentError(400, "INVALID_FILE", "The file has an invalid PDF signature.")
    return name, extension
