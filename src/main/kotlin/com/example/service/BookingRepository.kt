package com.example.service

import org.postgresql.util.PSQLException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.RowMapper
import org.springframework.jdbc.core.simple.JdbcClient
import org.springframework.stereotype.Repository
import org.springframework.transaction.annotation.Transactional
import java.time.OffsetDateTime

@Repository
class BookingRepository(private val jdbc: JdbcClient) {
    private val mapper = RowMapper { row, _ ->
        Booking(
            row.getLong("id"),
            row.getLong("room_id"),
            row.getString("email"),
            row.getObject("starts_at", OffsetDateTime::class.java),
            row.getObject("ends_at", OffsetDateTime::class.java),
            BookingStatus.valueOf(row.getString("status")),
        )
    }

    @Transactional
    fun create(key: String, request: CreateBooking): Booking {
        // Serialize only retries of the same key. The unique index arbitrates competing keys.
        val acquired = jdbc.sql("SELECT pg_try_advisory_xact_lock(hashtextextended(:key, 0))")
            .param("key", key).query(Boolean::class.javaObjectType).single()
        if (!acquired) {
            fail(409, "request-in-progress", "Запрос ещё выполняется", "Повторите запрос позже с тем же Idempotency-Key.")
        }

        val previous = jdbc.sql("SELECT * FROM bookings WHERE idempotency_key = :key")
            .param("key", key).query(mapper).optional().orElse(null)
        if (previous != null) {
            if (previous.roomId != request.roomId || previous.email != request.email ||
                !previous.startsAt.isEqual(request.startsAt) || !previous.endsAt.isEqual(request.endsAt)
            ) {
                fail(400, "idempotency-key-reused", "Ключ уже использован", "Для других данных укажите новый Idempotency-Key.")
            }
            // Replay the original response even if the booking was cancelled later.
            return previous.copy(status = BookingStatus.ACTIVE)
        }

        try {
            return jdbc.sql(
                """
                INSERT INTO bookings (room_id, email, starts_at, ends_at, idempotency_key)
                VALUES (:roomId, :email, :startsAt, :endsAt, :key)
                RETURNING *
                """.trimIndent()
            ).param("roomId", request.roomId).param("email", request.email)
                .param("startsAt", request.startsAt).param("endsAt", request.endsAt)
                .param("key", key).query(mapper).single()
        } catch (ex: DataIntegrityViolationException) {
            val constraint = (ex.mostSpecificCause as? PSQLException)?.serverErrorMessage?.constraint
            when (constraint) {
                "bookings_room_fk" -> fail(404, "room-not-found", "Переговорная не найдена",
                    "Переговорная с номером ${request.roomId} не найдена.")
                "bookings_active_slot_uq" -> fail(409, "slot-taken", "Переговорная занята",
                    "На эту переговорную с теми же началом и окончанием уже есть активная заявка.")
                else -> throw ex
            }
        }
    }

    fun get(id: Long): Booking = jdbc.sql("SELECT * FROM bookings WHERE id = :id")
        .param("id", id).query(mapper).optional().orElseThrow { notFound(id) }

    fun cancel(id: Long): Booking {
        val cancelled = jdbc.sql(
            "UPDATE bookings SET status = 'CANCELLED' WHERE id = :id AND status = 'ACTIVE' RETURNING *"
        ).param("id", id).query(mapper).optional()
        if (cancelled.isPresent) return cancelled.get()
        get(id)
        fail(409, "booking-already-cancelled", "Заявка уже отменена", "Заявка с номером $id уже отменена.")
    }

    fun list(status: BookingStatus?, page: Int, size: Int): BookingPage {
        val request = BookingPageRequest(page, size)
        val items = jdbc.sql(
            """
            SELECT * FROM bookings
            WHERE (CAST(:status AS text) IS NULL OR status = :status)
            ORDER BY id LIMIT :limit OFFSET :offset
            """.trimIndent()
        ).param("status", status?.name)
            .param("limit", request.limit)
            .param("offset", request.offset)
            .query(mapper).list()
        return request.toPage(items)
    }

    private fun notFound(id: Long) =
        BookingProblem(404, "booking-not-found", "Заявка не найдена", "Заявка с номером $id не найдена.")
}
