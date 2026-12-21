package com.example.service

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.OffsetDateTime

class BookingPageRequestTest {
    private val start = OffsetDateTime.parse("2027-01-15T10:00:00+03:00")
    private val bookings = (1L..4L).map { id ->
        Booking(id, id, "anna@example.com", start, start.plusHours(1), BookingStatus.ACTIVE)
    }

    @Test
    fun nextPageStartsWithTheExtraBooking() {
        val request = BookingPageRequest(page = 0, size = 2)
        assertEquals(3L, request.limit)
        val first = request.toPage(bookings.take(request.limit.toInt()))
        assertTrue(first.hasNext)
        assertEquals(listOf(1L, 2L), first.items.map { it.id })

        val next = BookingPageRequest(first.page + 1, first.size)
        assertEquals(2L, next.offset)
        assertEquals(3L, bookings[next.offset.toInt()].id)
    }

    @Test
    fun fullLastPageHasNoNextPage() {
        val request = BookingPageRequest(page = 1, size = 2)
        val last = request.toPage(bookings.drop(request.offset.toInt()))
        assertEquals(listOf(3L, 4L), last.items.map { it.id })
        assertFalse(last.hasNext)
    }

    @Test
    fun rejectsNonPositivePageSize() {
        for (size in listOf(0, -1)) {
            assertThrows(IllegalArgumentException::class.java) {
                BookingPageRequest(page = 0, size = size)
            }
        }
    }
}
