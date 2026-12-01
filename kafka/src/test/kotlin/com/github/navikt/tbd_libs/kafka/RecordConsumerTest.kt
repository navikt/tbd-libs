package com.github.navikt.tbd_libs.kafka

import com.github.navikt.tbd_libs.test_support.KafkaContainers
import com.github.navikt.tbd_libs.test_support.TestTopic
import com.github.navikt.tbd_libs.test_support.kafkaTest
import org.apache.kafka.clients.admin.NewTopic
import org.apache.kafka.clients.consumer.ConsumerConfig
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.common.TopicPartition
import org.apache.kafka.common.serialization.IntegerDeserializer
import org.apache.kafka.common.serialization.IntegerSerializer
import org.apache.kafka.common.serialization.LongDeserializer
import org.apache.kafka.common.serialization.LongSerializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Properties
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class RecordConsumerTest {
    private companion object {
        private val kafkaContainer = KafkaContainers.container("tbd-libs-kafka")
    }

    @Test
    fun `behandler alle meldingene og committer etter den siste`() {
        recordConsumerTest {
            send("1", "melding 1")
            send("2", "melding 2")
            send("3", null)
            send("4", "melding 4")
            send("5", "melding 5")
            producer.flush()

            val mottatt = CopyOnWriteArrayList<ConsumerRecord<String, String>>()
            val recordConsumer = factory.createRecordConsumer(groupId, listOf(topicnavn), properties) { mottatt.add(it) }
            val kjøring = kjør(recordConsumer::run)

            venterPå { mottatt.size == 5 }
            recordConsumer.stop()

            kjøring.venterPåAtDenReturnerer()
            assertEquals(listOf("melding 1", "melding 2", null, "melding 4", "melding 5"), mottatt.map { it.value() })
            assertEquals(5L, committetPosisjon())
        }
    }

    @Test
    fun `committer det som er ferdig behandlet og kaster feilen videre når håndtereren feiler`() {
        recordConsumerTest {
            (1..5).forEach { send("$it", "melding $it") }
            producer.flush()

            val feil = IllegalStateException("håndtereren feilet")
            val mottatt = CopyOnWriteArrayList<String>()
            val recordConsumer =
                factory.createRecordConsumer(groupId, listOf(topicnavn), properties) {
                    if (it.value() == "melding 3") throw feil
                    mottatt.add(it.value())
                }

            val kastet = kjør(recordConsumer::run).venterPåFeil()

            assertEquals(feil, kastet)
            assertEquals(listOf("melding 1", "melding 2"), mottatt)
            assertEquals(2L, committetPosisjon())

            val mottattAvNyKonsument = CopyOnWriteArrayList<String>()
            val nyKonsument = factory.createRecordConsumer(groupId, listOf(topicnavn), properties) { mottattAvNyKonsument.add(it.value()) }
            val kjøring = kjør(nyKonsument::run)
            venterPå { mottattAvNyKonsument.size == 3 }
            nyKonsument.stop()
            kjøring.venterPåAtDenReturnerer()
            assertEquals(listOf("melding 3", "melding 4", "melding 5"), mottattAvNyKonsument)
        }
    }

    @Test
    fun `stop midt i en melding lar meldingen bli ferdig og committer den`() {
        recordConsumerTest {
            (1..5).forEach { send("$it", "melding $it") }
            producer.flush()

            val melding2Startet = CountDownLatch(1)
            val fortsettMelding2 = CountDownLatch(1)
            val mottatt = CopyOnWriteArrayList<String>()
            val recordConsumer =
                factory.createRecordConsumer(groupId, listOf(topicnavn), properties) {
                    if (it.value() == "melding 2") {
                        melding2Startet.countDown()
                        fortsettMelding2.await()
                    }
                    mottatt.add(it.value())
                }
            val kjøring = kjør(recordConsumer::run)

            assertTrue(melding2Startet.await(15, TimeUnit.SECONDS))
            recordConsumer.stop()
            fortsettMelding2.countDown()

            kjøring.venterPåAtDenReturnerer()
            assertEquals(listOf("melding 1", "melding 2"), mottatt)
            assertEquals(2L, committetPosisjon())
        }
    }

    @Test
    fun `stop mens poll venter får run til å returnere`() {
        recordConsumerTest {
            val recordConsumer = factory.createRecordConsumer(groupId, listOf(topicnavn), properties) { error("Ingen meldinger på topicen") }
            val kjøring = kjør(recordConsumer::run)

            venterPå {
                adminClient
                    .describeConsumerGroups(listOf(groupId))
                    .all()
                    .get()
                    .getValue(groupId)
                    .members()
                    .isNotEmpty()
            }
            recordConsumer.stop()

            kjøring.venterPåAtDenReturnerer()
            assertNull(committetPosisjon())
        }
    }

    @Test
    fun `avviser auto-commit`() {
        recordConsumerTest {
            properties[ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG] = "true"
            assertThrows<IllegalArgumentException> {
                factory.createRecordConsumer(groupId, listOf(topicnavn), properties) {}
            }
        }
    }

    @Test
    fun `bruker deserializerne fra appen`() {
        recordConsumerTest {
            testTopic.send(42, 1337L, IntegerSerializer(), LongSerializer())
            producer.flush()

            val mottatt = CopyOnWriteArrayList<ConsumerRecord<Int, Long>>()
            val recordConsumer =
                factory.createRecordConsumer(groupId, listOf(topicnavn), IntegerDeserializer(), LongDeserializer(), properties) {
                    mottatt.add(it)
                }
            val kjøring = kjør(recordConsumer::run)

            venterPå { mottatt.size == 1 }
            recordConsumer.stop()

            kjøring.venterPåAtDenReturnerer()
            assertEquals(42, mottatt.single().key())
            assertEquals(1337L, mottatt.single().value())
        }
    }

    private class Kjøring(
        private val tråd: Thread,
        private val feil: () -> Throwable?,
    ) {
        fun venterPåAtDenReturnerer() {
            venterPåSlutt()
            feil()?.let { throw AssertionError("run() kastet en feil", it) }
        }

        fun venterPåFeil(): Throwable {
            venterPåSlutt()
            return checkNotNull(feil()) { "run() kastet ingen feil" }
        }

        private fun venterPåSlutt() {
            tråd.join(TimeUnit.SECONDS.toMillis(15))
            assertFalse(tråd.isAlive, "run() returnerte ikke")
        }
    }

    private fun kjør(block: () -> Unit): Kjøring {
        var feil: Throwable? = null
        val tråd = thread { feil = runCatching(block).exceptionOrNull() }
        return Kjøring(tråd) { feil }
    }

    private fun venterPå(betingelse: () -> Boolean) {
        val frist = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(15)
        while (!betingelse()) {
            assertTrue(System.currentTimeMillis() < frist, "Betingelsen ble ikke oppfylt innen fristen")
            Thread.sleep(50)
        }
    }

    private class RecordConsumerTestContext(
        val testTopic: TestTopic,
        connectionProperties: Properties,
    ) {
        val topicnavn = testTopic.topicnavn
        val producer = testTopic.producer
        val adminClient = testTopic.adminClient
        val groupId = "record-consumer-${UUID.randomUUID()}"
        val factory = ConsumerProducerFactory(TestConfig(connectionProperties))
        val properties =
            Properties().apply {
                put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest")
            }

        fun send(
            key: String,
            value: String?,
        ) = testTopic.send(key, value)

        fun committetPosisjon(): Long? =
            adminClient
                .listConsumerGroupOffsets(groupId)
                .partitionsToOffsetAndMetadata()
                .get()[TopicPartition(topicnavn, 0)]
                ?.offset()
    }

    private fun recordConsumerTest(block: RecordConsumerTestContext.() -> Unit) {
        kafkaTest(kafkaContainer) {
            adminClient.createTopics(listOf(NewTopic(topicnavn, 1, 1))).all().get()
            RecordConsumerTestContext(this, kafkaContainer.connectionProperties).block()
        }
    }

    private class TestConfig(
        private val connectionProperties: Properties,
    ) : Config {
        override fun producerConfig(properties: Properties) =
            Properties().apply {
                putAll(connectionProperties)
                putAll(properties)
            }

        override fun consumerConfig(
            groupId: String,
            properties: Properties,
        ) = Properties().apply {
            putAll(connectionProperties)
            putAll(properties)
            put(ConsumerConfig.GROUP_ID_CONFIG, groupId)
        }

        override fun adminConfig(properties: Properties) =
            Properties().apply {
                putAll(connectionProperties)
                putAll(properties)
            }
    }
}
