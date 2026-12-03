package com.pet001kambala.utils

import java.net.ConnectException
import java.net.SocketException
import java.sql.SQLException
import org.slf4j.LoggerFactory


sealed class Results {

    companion object {
        fun loading() = Loading
    }

    object Loading : Results()

    class Success<T>(
            val data: T? = null,
            val code: CODE
    ) : Results() {
        enum class CODE {
            WRITE_SUCCESS,
            UPDATE_SUCCESS,
            LOAD_SUCCESS,
            DELETE_SUCCESS,
        }
    }

    class Error(e: Exception) : Results() {
        companion object { private val logger = LoggerFactory.getLogger(Results::class.java) }

        enum class CODE {
            DUPLICATE_WAYBILL,
            DUPLICATE_BIN,
            NO_CONNECTION,
            UNKNOWN
        }

        val code: CODE = when {
            e is DuplicateWaybillException -> CODE.DUPLICATE_WAYBILL
            generateSequence<Throwable>(e) { it.cause }.filterIsInstance<SQLException>().any {
                it.errorCode == 1062 && it.message.orEmpty().contains("uq_active_waybill_bin", ignoreCase = true)
            } -> CODE.DUPLICATE_BIN
            e is SocketException || e is ConnectException -> CODE.NO_CONNECTION
            else -> {
                logger.error("Unhandled exception in Results.Error:", e)
                CODE.UNKNOWN
            }
        }

        class DuplicateVehicleException : Exception()
        class InvalidOdoMeterException : Exception()
        class InsufficientFuelException: Exception()
        class DuplicateWaybillException: Exception()
    }
}
