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

data class CreateBooking(
    val roomId: Long?,
    @field:jakarta.validation.constraints.Email val email: String?,
    val startsAt: OffsetDateTime?,
    val endsAt: OffsetDateTime?,
)
