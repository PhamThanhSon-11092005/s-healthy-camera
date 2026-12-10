"""Bounded SQLite outbox for deliveries to one camera and backend."""
from contextlib import closing
import json
import os
import sqlite3
import time
from uuid import uuid4

OVERDUE_SECONDS = 24 * 60 * 60
MAX_EVENTS = 512
MAX_PAYLOAD_BYTES = 32 * 1024
MAX_DATABASE_BYTES = 24 * 1024 * 1024


class OutboxFull(ValueError):
    pass


class EventOutbox:
    def __init__(self, path, origin, camera, now=time.time):
        path.parent.mkdir(mode=0o777 if os.name == "nt" else 0o700, parents=True, exist_ok=True)
        self.origin, self.camera = origin, str(camera)
        self.run_id = str(uuid4())
        self.now = now
        self.overdue_count = 0
        self.db = sqlite3.connect(path, timeout=5)
        try:
            self.db.execute("PRAGMA journal_mode=DELETE")
            self.db.execute("PRAGMA synchronous=FULL")
            with closing(self.db.execute("PRAGMA page_size")) as pages:
                page_size = pages.fetchone()[0]
            self.db.execute(f"PRAGMA max_page_count={MAX_DATABASE_BYTES // page_size}")
            self.db.execute("""
                CREATE TABLE IF NOT EXISTS pending_event (
                    sequence INTEGER PRIMARY KEY,
                    origin TEXT NOT NULL,
                    camera TEXT NOT NULL,
                    event_id TEXT NOT NULL,
                    payload TEXT NOT NULL,
                    enqueued_at REAL NOT NULL,
                    run_id TEXT NOT NULL,
                    attempted INTEGER NOT NULL DEFAULT 0,
                    UNIQUE (origin, camera, event_id)
                )
            """)
        except Exception:
            self.db.close()
            raise

    def __enter__(self):
        return self

    def __exit__(self, *_):
        self.db.close()

    def warn_overdue(self):
        count = self.db.execute("""
            SELECT count(*) FROM pending_event WHERE origin=? AND camera=? AND enqueued_at<=?
        """, (self.origin, self.camera, self.now() - OVERDUE_SECONDS)).fetchone()[0]
        if count and count != self.overdue_count:
            print(f"Monitor outbox: {count} unsent event(s) older than 24 hours retained for delivery.", flush=True)
        self.overdue_count = count

    def enqueue(self, payloads):
        if not payloads:
            return
        encoded = [(body["eventId"], json.dumps(body, allow_nan=False, separators=(",", ":"))) for body in payloads]
        if any(len(body) > MAX_PAYLOAD_BYTES for _, body in encoded):
            raise OutboxFull("Monitor outbox payload exceeded its storage limit.")
        with self.db:
            # Serialize the write and capacity check across local worker processes.
            self.db.execute("BEGIN IMMEDIATE")
            for event_id, body in encoded:
                self.db.execute("""
                    INSERT INTO pending_event(origin, camera, event_id, payload, enqueued_at, run_id)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(origin, camera, event_id) DO NOTHING
                """, (self.origin, self.camera, event_id, body, self.now(), self.run_id))
            if self.db.execute("SELECT count(*) FROM pending_event").fetchone()[0] > MAX_EVENTS:
                raise OutboxFull("Monitor outbox is full. Unsent events already stored were preserved.")

    def pending_count(self):
        return self.db.execute("SELECT count(*) FROM pending_event WHERE origin=? AND camera=?",
                               (self.origin, self.camera)).fetchone()[0]

    def begin_delivery(self):
        with self.db:
            self.db.execute("BEGIN IMMEDIATE")
            row = self.db.execute("""
                SELECT event_id, payload, run_id, attempted FROM pending_event
                WHERE origin=? AND camera=? ORDER BY sequence LIMIT 1
            """, (self.origin, self.camera)).fetchone()
            if row is None:
                return None
            event_id, payload, run_id, attempted = row
            self.db.execute("UPDATE pending_event SET attempted=1 WHERE origin=? AND camera=? AND event_id=?",
                            (self.origin, self.camera, event_id))
        try:
            body = json.loads(payload)
        except json.JSONDecodeError as error:
            raise ValueError("Monitor outbox contains an unreadable event. The original row was retained.") from error
        if not isinstance(body, dict) or body.get("eventId") != event_id:
            raise ValueError("Monitor outbox event identity does not match its stored record. The row was retained.")
        body["historyOnly"] = bool(attempted or self.run_id != run_id)
        return body

    def complete(self, event_id):
        with self.db:
            self.db.execute("DELETE FROM pending_event WHERE origin=? AND camera=? AND event_id=?",
                            (self.origin, self.camera, event_id))
