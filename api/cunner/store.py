"""A small SQLite store with the table interface the call engine uses: rows are JSON, keyed by partition and row
key. Everything Cunner keeps server-side lives here, and most of it is deleted within hours (calls.py, KEEP)."""
import json
import sqlite3
import threading


class Store:
    def __init__(self, path=":memory:"):
        self.conn = sqlite3.connect(path, check_same_thread=False, isolation_level=None)
        self.conn.execute("PRAGMA journal_mode=WAL") if path != ":memory:" else None
        self.conn.execute("CREATE TABLE IF NOT EXISTS rows (tbl TEXT, pk TEXT, rk TEXT, row TEXT, "
                          "PRIMARY KEY (tbl, pk, rk))")
        self.lock = threading.RLock()

    def get(self, table, pk, rk):
        with self.lock:
            r = self.conn.execute("SELECT row FROM rows WHERE tbl=? AND pk=? AND rk=?", (table, pk, rk)).fetchone()
        return json.loads(r[0]) if r else None

    def put(self, table, pk, rk, row):
        with self.lock:
            self.conn.execute("INSERT OR REPLACE INTO rows (tbl, pk, rk, row) VALUES (?, ?, ?, ?)",
                              (table, pk, rk, json.dumps(row)))

    def delete(self, table, pk, rk):
        with self.lock:
            self.conn.execute("DELETE FROM rows WHERE tbl=? AND pk=? AND rk=?", (table, pk, rk))

    def query(self, table, pk=None):
        """[(rk, row)] for a partition, or the whole table."""
        with self.lock:
            if pk is None:
                rs = self.conn.execute("SELECT rk, row FROM rows WHERE tbl=? ORDER BY pk, rk", (table,)).fetchall()
            else:
                rs = self.conn.execute("SELECT rk, row FROM rows WHERE tbl=? AND pk=? ORDER BY rk", (table, pk)).fetchall()
        return [(rk, json.loads(row)) for rk, row in rs]

    def scan(self, table):
        """[(pk, rk, row)] for the whole table."""
        with self.lock:
            rs = self.conn.execute("SELECT pk, rk, row FROM rows WHERE tbl=? ORDER BY pk, rk", (table,)).fetchall()
        return [(pk, rk, json.loads(row)) for pk, rk, row in rs]

    def count(self, table, pk=None):
        with self.lock:
            if pk is None:
                return self.conn.execute("SELECT COUNT(*) FROM rows WHERE tbl=?", (table,)).fetchone()[0]
            return self.conn.execute("SELECT COUNT(*) FROM rows WHERE tbl=? AND pk=?", (table, pk)).fetchone()[0]
