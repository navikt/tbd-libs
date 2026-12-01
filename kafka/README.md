Kafka
================

Noen ting er bare greit å få med på kjøpet!

## Komme i gang

Les vanlige topics med `RecordConsumer`. Den committer bare meldinger som er ferdig behandlet, så ingen meldinger blir hoppet over.

Rapid-apper registrerer konsumenten på rapiden med [`record-consumer` i sykepenger-libs](https://github.com/navikt/sykepenger-libs/blob/main/record-consumer/README.md).

```kotlin
private val config = AivenConfig.default
private val factory = ConsumerProducerFactory(config)

private val properties = Properties().apply {
    this[ConsumerConfig.AUTO_OFFSET_RESET_CONFIG] = "earliest"
}

private val producer = factory.createProducer(withShutdownHook = false)

private val consumer = factory.createRecordConsumer("min-consumergruppe", listOf("min_topic"), properties) { record ->
    /* gjør noe med meldingen */
    producer.send(ProducerRecord("annen_topic", record.key(), "svar")).get()
}

fun main() {
    val tråd = thread {
        try {
            consumer.run()
        } catch (err: Exception) {
            log.error("Konsumenten feilet, stopper appen", err)
            exitProcess(1)
        }
    }
    Runtime.getRuntime().addShutdownHook(Thread {
        consumer.stop()
        tråd.join()
        producer.close()
    })
}
```

### Dette har appen ansvaret for

- Å kjøre `run()` i en egen tråd eller coroutine og kalle `stop()` når poden stopper.
- Å stoppe poden når `run()` kaster en feil.
- Å sende ferdig det håndtereren sender før den returnerer, og å lukke produceren først etter at konsumenten har stoppet.
- MDC og metrikker.
- At håndtereren tåler at en melding leses på nytt.
