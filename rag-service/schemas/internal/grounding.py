"""Independent structured self-check result for an evidence-grounded answer."""
from pydantic import BaseModel, ConfigDict, StrictBool


class GroundingVerdict(BaseModel):
    model_config = ConfigDict(extra="forbid")
    supported: StrictBool
