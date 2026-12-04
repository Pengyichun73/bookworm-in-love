class LyricError(Exception):
    def __init__(self, code, message, retryable=False, uncertain=False):
        super().__init__(message)
        self.code = code
        self.retryable = retryable
        self.uncertain = uncertain
