package com.example.service

import jakarta.validation.Validator
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import java.net.URI

@RestController
@RequestMapping("/bookings")
class BookingController(private val repository: BookingRepository, private val validator: Validator) {
    @PostMapping
    fun create(
        @RequestHeader("Idempotency-Key", required = false) key: String?,
        @RequestBody request: CreateBooking,
    ): ResponseEntity<Booking> {
        if (key == null) fail(400, "missing-idempotency-key", "Не указан ключ идемпотентности", "Передайте заголовок Idempotency-Key.")
        if (key.isBlank()) fail(400, "empty-idempotency-key", "Пустой ключ идемпотентности", "Значение Idempotency-Key не должно быть пустым.")
        val room = request.roomId ?: missing("roomId")
        val email = request.email ?: missing("email")
        val start = request.startsAt ?: missing("startsAt")
        val end = request.endsAt ?: missing("endsAt")
        if (room <= 0 || email.isBlank() || validator.validate(request).isNotEmpty()) {
            fail(400, "invalid-data", "Неверный формат данных", "Проверьте номер переговорной и адрес электронной почты.")
        }
        if (!end.isAfter(start)) {
            fail(400, "invalid-interval", "Неверный период бронирования", "Время окончания должно быть позже времени начала.")
        }
        val booking = repository.create(key, request)
        return ResponseEntity.created(URI.create("/bookings/${booking.id}")).body(booking)
    }

    @GetMapping("/{id}")
    fun get(@PathVariable id: String) = repository.get(bookingId(id))

    @PostMapping("/{id}/cancellations")
    fun cancel(@PathVariable id: String) = repository.cancel(bookingId(id))

    @GetMapping
    fun list(@RequestParam status: String?, @RequestParam page: String?, @RequestParam size: String?): BookingPage {
        val filter = status?.let { value ->
            BookingStatus.entries.find { it.name == value }
                ?: fail(400, "invalid-status", "Неизвестный статус", "Укажите ACTIVE или CANCELLED.")
        }
        val number = (page ?: "0").toIntOrNull()?.takeIf { it >= 0 }
            ?: fail(400, "invalid-page", "Неверный номер страницы", "Номер страницы должен быть целым числом от нуля.")
        val limit = (size ?: "20").toIntOrNull()?.takeIf { it > 0 }
            ?: fail(400, "invalid-size", "Неверный размер страницы", "Размер страницы должен быть положительным целым числом.")
        return repository.list(filter, number, limit)
    }

    private fun bookingId(value: String) = value.toLongOrNull()?.takeIf { it > 0 }
        ?: fail(400, "invalid-booking-id", "Неверный номер заявки", "Укажите положительный целый номер заявки в диапазоне int64.")

    private fun missing(name: String): Nothing =
        fail(400, "missing-field", "Пропущено обязательное поле", "Укажите поле $name.")
}
