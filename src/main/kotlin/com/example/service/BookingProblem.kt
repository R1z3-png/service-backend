package com.example.service

import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.net.URI
import java.util.UUID

class BookingProblem(val status: Int, val code: String, val title: String, val detail: String) : RuntimeException(code)

fun fail(status: Int, code: String, title: String, detail: String): Nothing =
    throw BookingProblem(status, code, title, detail)

@RestControllerAdvice(assignableTypes = [BookingController::class])
class BookingProblemHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler
    fun problem(error: BookingProblem) =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(error.status), error.detail).apply {
            type = URI.create("/problems/${error.code}")
            title = error.title
            instance = URI.create("/errors/${UUID.randomUUID()}")
        }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun invalidData() = problem(BookingProblem(400, "invalid-data", "Неверный формат данных", "Проверьте формат полей заявки."))

    @ExceptionHandler
    fun internal(error: Exception): ProblemDetail {
        val response = problem(BookingProblem(500, "internal-server-error", "Внутренняя ошибка сервера", "Не удалось обработать запрос."))
        log.error("Ошибка обработки заявки ${response.instance}", error)
        return response
    }
}
