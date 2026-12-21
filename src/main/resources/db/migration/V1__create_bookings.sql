CREATE TABLE rooms (
    id bigint PRIMARY KEY
);

INSERT INTO rooms (id) VALUES (1), (2), (3);

CREATE TABLE bookings (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    room_id bigint NOT NULL CONSTRAINT bookings_room_fk REFERENCES rooms(id),
    email text NOT NULL,
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'CANCELLED')),
    idempotency_key text NOT NULL UNIQUE,
    CHECK (starts_at < ends_at)
);

CREATE UNIQUE INDEX bookings_active_slot_uq
    ON bookings (room_id, starts_at, ends_at)
    WHERE status = 'ACTIVE';
