package com.github.navikt.tbd_libs.rapids_and_rivers

import com.github.navikt.tbd_libs.kafka.ConsumerProducerFactory
import com.github.navikt.tbd_libs.kafka.RecordConsumer
import com.github.navikt.tbd_libs.test_support.KafkaContainers
import com.github.navikt.tbd_libs.test_support.TestTopic
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Properties
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.concurrent.thread

internal class RecordConsumerRegistreringTest {
    private companion object {
        private val kafkaContainer = KafkaContainers.container("tbd-rapid-and-rivers")
    }

    @Test
    fun `konsumenten starter når rapiden er klar, og håndtereren får meldingene`() =
        registreringTest {
            val mottatt = CopyOnWriteArrayList<String>()
            rapid.register(recordConsumer { mottatt.add(it.value()) })
            startRapid()

            (1..3).forEach { topic.send("$it", "melding $it") }

            await().atMost(20, SECONDS).until { mottatt.size == 3 }
            assertEquals(listOf("melding 1", "melding 2", "melding 3"), mottatt)
        }

    @Test
    fun `rapiden stopper når håndtereren kaster en feil`() =
        registreringTest {
            rapid.register(recordConsumer { error("håndtereren feilet") })
            startRapid()

            topic.send("1", "melding 1")

            venterPåAtRapidenHarStoppet()
            assertFalse(rapid.isRunning())
        }

    @Test
    fun `meldingen som er i gang blir ferdig før afterStop kalles når rapiden stopper`() =
        registreringTest {
            val meldingStartet = CountDownLatch(1)
            val fortsettMelding = CountDownLatch(1)
            val hendelser = CopyOnWriteArrayList<String>()
            rapid.register(
                recordConsumer {
                    meldingStartet.countDown()
                    fortsettMelding.await()
                    hendelser.add("melding ferdig")
                },
                afterStop = { hendelser.add("afterStop") },
            )
            startRapid()

            topic.send("1", "melding 1")
            assertTrue(meldingStartet.await(20, SECONDS))
            rapid.stop()
            fortsettMelding.countDown()

            venterPåAtRapidenHarStoppet()
            assertEquals(listOf("melding ferdig", "afterStop"), hendelser)
        }

    private class RegistreringTestContext(
        val rapid: KafkaRapid,
        val topic: TestTopic,
        private val factory: ConsumerProducerFactory,
    ) {
        private var rapidTråd: Thread? = null

        fun recordConsumer(håndterer: (ConsumerRecord<String, String>) -> Unit): RecordConsumer<String, String> =
            factory.createRecordConsumer(
                "record-consumer-${UUID.randomUUID()}",
                listOf(topic.topicnavn),
                Properties().apply { put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest") },
                håndterer,
            )

        fun startRapid() {
            rapidTråd = thread { rapid.start() }
        }

        fun venterPåAtRapidenHarStoppet() {
            val tråd = checkNotNull(rapidTråd) { "Rapiden er ikke startet" }
            tråd.join(SECONDS.toMillis(20))
            assertFalse(tråd.isAlive, "Rapiden stoppet ikke")
        }
    }

    private fun registreringTest(block: RegistreringTestContext.() -> Unit) {
        val (rapidTopic, topic) = kafkaContainer.nyeTopics(2)
        val factory = ConsumerProducerFactory(LocalKafkaConfig(kafkaContainer.connectionProperties))
        val rapid = KafkaRapid(factory, "kafkarapid-${UUID.randomUUID()}", rapidTopic.topicnavn, SimpleMeterRegistry())
        val context = RegistreringTestContext(rapid, topic, factory)
        try {
            context.block()
        } finally {
            rapid.stop()
            context.venterPåAtRapidenHarStoppet()
            kafkaContainer.droppTopics(listOf(rapidTopic, topic))
        }
    }
}
