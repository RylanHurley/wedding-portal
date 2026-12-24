class NotFoundError(Exception):
    """Same answer for "doesn't exist" and "not yours", so nobody can learn which weddings are real."""


class Problem(Exception):
    """Something the person can fix. The page knows the words for each kind."""

    def __init__(self, status: int, kind: str, fields: list[str] | None = None) -> None:
        super().__init__(kind)
        self.status = status
        self.kind = kind
        self.fields = fields or []
