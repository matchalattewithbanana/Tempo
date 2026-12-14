"""Count repository HTTP GET/HEAD attempts from Apache header events, never log raw headers."""

from collections import Counter
import re

HEADER = re.compile(
    r"\[DEBUG\]\s+\[(?:org\.apache\.http\.headers|org\.apache\.hc\.client5\.http\.headers)\]\s+"
    r"(http-outgoing-\d+)\s+(>>|<<)\s+(.+)$"
)
REQUEST = re.compile(r"^([A-Z]+) \S+ HTTP/\d(?:\.\d)?$")
HOST = re.compile(r"^Host:\s*(\S+)\s*$", re.IGNORECASE)
RESPONSE = re.compile(r"^HTTP/\d(?:\.\d)?\s+(\d{3})(?:\s|$)")
REPOSITORIES = {
    "repo.maven.apache.org": "central",
    "repo1.maven.org": "central",
    "maven-central.storage-download.googleapis.com": "central_mirror",
    "dl.google.com": "google",
    "maven.google.com": "google",
    "plugins.gradle.org": "plugin_portal",
    "plugins-artifacts.gradle.org": "plugin_portal",
    "jitpack.io": "jitpack",
}


class RepositoryTelemetry:
    def __init__(self):
        self.pending = set()
        self.active = {}
        self.counts = Counter()
        self.rate_limits = Counter()
        self.requests = 0
        self.unattributed = 0
        self.unattributed_429 = 0

    def feed(self, line):
        match = HEADER.search(line.rstrip())
        if not match:
            return
        connection, direction, message = match.groups()
        if direction == ">>":
            request = REQUEST.fullmatch(message)
            if request:
                if connection in self.pending:
                    self.pending.remove(connection)
                    self.unattributed += 1
                self.active.pop(connection, None)
                if request[1] in ("GET", "HEAD"):
                    self.requests += 1
                    self.pending.add(connection)
                return
            host = HOST.fullmatch(message)
            if host and connection in self.pending:
                self.pending.remove(connection)
                name = host[1].lower().removesuffix(":443").removesuffix(":80")
                category = REPOSITORIES.get(name, "other")
                self.counts[category] += 1
                self.active[connection] = category
        else:
            response = RESPONSE.match(message)
            if response and response[1] == "429":
                category = self.active.get(connection)
                if category is None:
                    self.unattributed_429 += 1
                else:
                    self.rate_limits[category] += 1

    def report(self, exit_code):
        unknown = self.unattributed + len(self.pending)
        # Zero header requests can mean a warm cache OR an unsupported logger.
        status = "no_request_events" if not self.requests else (
            "partial" if unknown or self.unattributed_429 else "observed"
        )
        keys = sorted(set(REPOSITORIES.values()) | {"other"})
        return {
            "format": 1,
            "status": status,
            "exit_code": exit_code,
            "get_head_attempts": self.requests,
            "unattributed": unknown,
            "unattributed_429": self.unattributed_429,
            "requests": {key: self.counts[key] for key in keys},
            "responses_429": {key: self.rate_limits[key] for key in keys},
        }
