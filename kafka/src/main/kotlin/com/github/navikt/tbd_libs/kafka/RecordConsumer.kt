package com.github.navikt.tbd_libs.kafka

import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.clients.consumer.ConsumerRecords
import org.apache.kafka.clients.consumer.KafkaConsumer
import org.apache.kafka.clients.consumer.OffsetAndMetadata
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.errors.WakeupException
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Leser meldinger fra [topics] og gir dem til [håndterer] én om gangen. Når håndtereren returnerer, er meldingen ferdig behandlet.
 *
 * Etter hver poll committes posisjonen etter siste melding som er ferdig behandlet, for hver partisjon.
 * Kaster håndtereren eller commiten en feil, committes det som er ferdig behandlet, consumeren lukkes og feilen kastes videre fra [run].
 *
 * Lages med [ConsumerProducerFactory.createRecordConsumer].
 */
class RecordConsumer<K, V> internal constructor(
    private val consumer: KafkaConsumer<K, V>,
    private val topics: List<String>,
    private val håndterer: (ConsumerRecord<K, V>) -> Unit,
) {
    private val running = AtomicBoolean(true)

    /** Blokkerer til [stop] er kalt eller noe feiler. */
    fun run() {
        consumer.use {
            consumer.subscribe(topics)
            while (running.get()) {
                val records =
                    try {
                        consumer.poll(Duration.ofSeconds(1))
                    } catch (err: WakeupException) {
                        if (running.get()) throw err
                        break
                    }
                behandle(records)
            }
        }
    }

    /**
     * Trådsikker. Meldingen som er i gang, blir ferdig. Resten av batchen behandles ikke.
     * Det som er behandlet, committes før [run] returnerer normalt.
     */
    fun stop() {
        if (running.compareAndSet(true, false)) consumer.wakeup()
    }

    private fun behandle(records: ConsumerRecords<K, V>) {
        val ferdigBehandlet = mutableMapOf<TopicPartition, OffsetAndMetadata>()
        try {
            for (record in records) {
                if (!running.get()) break
                håndterer(record)
                ferdigBehandlet[TopicPartition(record.topic(), record.partition())] = OffsetAndMetadata(record.offset() + 1)
            }
        } catch (err: Throwable) {
            try {
                commit(ferdigBehandlet)
            } catch (commitFeil: Throwable) {
                err.addSuppressed(commitFeil)
            }
            throw err
        }
        commit(ferdigBehandlet)
    }

    private fun commit(ferdigBehandlet: Map<TopicPartition, OffsetAndMetadata>) {
        if (ferdigBehandlet.isEmpty()) return
        try {
            consumer.commitSync(ferdigBehandlet)
        } catch (_: WakeupException) {
            // wakeup() fra stop() skal bare avbryte poll. Unntaket nullstiller wakeup-flagget, så neste forsøk går gjennom.
            consumer.commitSync(ferdigBehandlet)
        }
    }
}
