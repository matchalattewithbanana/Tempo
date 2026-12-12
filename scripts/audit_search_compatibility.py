"""Demonstrate why token-based FTS cannot silently replace literal substring search."""
import sqlite3

TITLES = [
    "Radiohead", "Creep", "Dreams", "Daydreaming", "Beyoncé", "Beyonce",
    "空の音", "100%_Real", "Rock & Roll", "a_b", "a b",
]
QUERIES = ["head", "ream", "re", "空", "の音", "100%", "_", "a_b",
           "Beyonce", "beyoncé", "Radio", "Rock &"]


def main():
    with sqlite3.connect(":memory:") as db:
        db.execute("CREATE TABLE tracks(id INTEGER PRIMARY KEY, title TEXT)")
        db.executemany("INSERT INTO tracks(title) VALUES (?)", [(s,) for s in TITLES])
        supported = []
        for name, ddl in [
            ("search4", "CREATE VIRTUAL TABLE search4 USING fts4(title, tokenize=unicode61)"),
            ("search5", "CREATE VIRTUAL TABLE search5 USING fts5(title, tokenize=trigram)"),
        ]:
            try:
                db.execute(ddl)
                db.execute(f"INSERT INTO {name}(rowid,title) SELECT id,title FROM tracks")
                supported.append(name)
            except sqlite3.OperationalError as exc:
                print(name, "unavailable:", exc)
        print("SQLite:", sqlite3.sqlite_version)
        mismatches = dict.fromkeys(supported, 0)
        for query in QUERIES:
            baseline = {row[0] for row in db.execute(
                "SELECT title FROM tracks WHERE INSTR(LOWER(title), LOWER(?)) > 0", (query,)
            )}
            # Quote the MATCH expression so punctuation is not parsed as operators.
            phrase = '"' + query.replace('"', '""') + '"'
            print(repr(query), "substring", sorted(baseline))
            for name in supported:
                result = {row[0] for row in db.execute(
                    f"SELECT title FROM {name} WHERE {name} MATCH ?", (phrase,)
                )}
                mismatches[name] += result != baseline
                print("  ", name, sorted(result), "match" if result == baseline else "DIFF")
        print("Mismatches out of", len(QUERIES), "queries:", mismatches)
        for name in supported:
            assert mismatches[name] > 0, "fixture must expose non-equivalence"


if __name__ == "__main__":
    main()
