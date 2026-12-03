package com.pet001kambala.repo

import com.pet001kambala.model.BinTransaction
import com.pet001kambala.utils.Results
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.hibernate.Session
import org.slf4j.LoggerFactory
import tornadofx.*
import java.sql.Timestamp
import java.time.LocalDate


class BinTransactionRepo : AbstractRepo<BinTransaction>() {

    private val logger = LoggerFactory.getLogger(BinTransactionRepo::class.java)

    suspend fun loadCurrentTransactionBins(waybill: String) = loadHistory(
        "t.waybill_number = :waybill", mapOf("waybill" to waybill)
    )

    suspend fun loadTodaysBins(): Results {
        val today = LocalDate.now()
        return loadHistory(
            "t.transaction_date >= :start AND t.transaction_date < :end",
            mapOf("start" to Timestamp.valueOf(today.atStartOfDay()),
                  "end" to Timestamp.valueOf(today.plusDays(1).atStartOfDay()))
        )
    }

    private suspend fun loadHistory(filter: String, parameters: Map<String, Any>): Results =
        withContext(Dispatchers.IO) {
            try {
                val factory = checkNotNull(sessionFactory) { "Database connection unavailable." }
                factory.openSession().use { session ->
                    val query = session.createNativeQuery(
                        "SELECT t.* FROM bins_transactions t WHERE t.deleted = false AND $filter " +
                            "ORDER BY t.transaction_date DESC, t.id DESC",
                        BinTransaction::class.java
                    )
                    parameters.forEach { (name, value) -> query.setParameter(name, value) }
                    Results.Success(data = query.resultList.toObservable(), code = Results.Success.CODE.LOAD_SUCCESS)
                }
            } catch (e: Exception) {
                logger.error("Error loading bin history", e)
                Results.Error(e)
            }
    }

    suspend fun findBinTransaction(waybill: String, binNumber: String): Results {
        var session: Session? = null
        return try {
            withContext(Dispatchers.Default){
                val qryStr = "SELECT * FROM bins_transactions t WHERE t.waybill_number=:waybill AND t.bin_number=:binNumber AND t.deleted=false"
                logger.debug("Executing findBinTransaction query for waybill={}, binNumber={}", waybill, binNumber)
                val connection = checkNotNull(sessionFactory) { "Database connection unavailable." }.openSession()
                session = connection
                val data = connection.createNativeQuery(qryStr, BinTransaction::class.java)
                    .setParameter("waybill", waybill)
                    .setParameter("binNumber", binNumber)
                    .resultList
                    .filterNotNull()
                    .toObservable()
                Results.Success(data = data,code= Results.Success.CODE.LOAD_SUCCESS)
            }
        }
        catch (e: Exception){
            logger.error("Error finding bin transaction for waybill={}, binNumber={}", waybill, binNumber, e)
            Results.Error(e)
        }
        finally {
            session?.close()
        }
    }
}
