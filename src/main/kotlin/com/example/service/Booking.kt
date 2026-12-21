package com.example.service

import java.time.OffsetDateTime

enum class BookingStatus { ACTIVE, CANCELLED }

data class Booking(
    val id: Long,
    val roomId: Long,
    val email: String,
    val startsAt: OffsetDateTime,
    val endsAt: OffsetDateTime,
    val status: BookingStatus,
)

data class BookingPage(val items: List<Booking>, val page: Int, val size: Int, val hasNext: Boolean)

internal class BookingPageRequest(val page: Int, val size: Int) {
    init {
        require(page >= 0) { "Номер страницы не может быть отрицательным" }
        require(size > 0) { "Размер страницы должен быть положительным" }
    }

    val offset = page.toLong() * size
    // Дополнительная запись показывает, есть ли следующая страница.
    val limit = size.toLong() + 1

    fun toPage(rows: List<Booking>) =
        BookingPage(rows.take(size), page, size, hasNext = rows.size > size)
}

data class CreateBooking(
    val roomId: Long?,
    @field:jakarta.validation.constraints.Email val email: String?,
    val startsAt: OffsetDateTime?,
    val endsAt: OffsetDateTime?,
)
