package com.github.navikt.tbd_libs.test_support

import org.apache.kafka.clients.CommonClientConfigs
import org.testcontainers.DockerClientFactory
import org.testcontainers.kafka.ConfluentKafkaContainer
import org.testcontainers.utility.DockerImageName
import java.util.Properties
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

/**
 * Starter en Kafka-testcontainer. Er miljøvariabelen `TEST_KAFKA_BOOTSTRAP_SERVERS` satt,
 * brukes Kafka på den adressen i stedet, og topicene får et unikt prefiks per kjøring.
 */
class KafkaContainer(
    private val appnavn: String,
    private val eksterneBootstrapServers: String? = System.getenv("TEST_KAFKA_BOOTSTRAP_SERVERS")?.takeIf { it.isNotBlank() },
) {
    private val instance by lazy {
        ConfluentKafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.7.1")).apply {
            withCreateContainerCmdModifier { command -> command.withName(appnavn) }
            withReuse(true)
            withLabel("app-navn", appnavn)
            DockerClientFactory.lazyClient().apply {
                this
                    .listContainersCmd()
                    .exec()
                    .filter { it.labels["app-navn"] == appnavn }
                    .forEach {
                        killContainerCmd(it.id).exec()
                        removeContainerCmd(it.id).withForce(true).exec()
                    }
            }
            println("Starting kafka container")
            start()
        }
    }

    private val topicCount = AtomicInteger(0)
    private val topicprefiks = if (eksterneBootstrapServers == null) "test.topic" else "test.topic.$appnavn.${UUID.randomUUID()}"

    val connectionProperties by lazy {
        val bootstrapServers = eksterneBootstrapServers ?: instance.bootstrapServers
        Properties().apply {
            println("Bootstrap servers: $bootstrapServers")
            put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers)
        }
    }

    fun nyTopic(): TestTopic = nyeTopics(1).single()

    fun nyeTopics(antall: Int): List<TestTopic> = (0..<antall).map { TestTopic("$topicprefiks.${topicCount.incrementAndGet()}", connectionProperties) }

    fun droppTopic(testTopic: TestTopic) {
        droppTopics(listOf(testTopic))
    }

    @SuppressWarnings("unused")
    fun droppTopics(testTopics: List<TestTopic>) {
        // todo: fremtidig api?
    }
}

fun kafkaTest(
    kafkaContainer: KafkaContainer,
    testBlock: TestTopic.() -> Unit,
) {
    val testTopic = kafkaContainer.nyTopic()
    try {
        testBlock(testTopic)
    } finally {
        kafkaContainer.droppTopic(testTopic)
    }
}
