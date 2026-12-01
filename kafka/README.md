Kafka
================

Noen ting er bare greit å få med på kjøpet!

## Komme i gang

Les vanlige topics med `RecordConsumer`. Den committer bare meldinger som er ferdig behandlet, også når en melding feiler, så ingen meldinger blir hoppet over.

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

Med andre deserializere, for eksempel Avro, bruker du varianten som tar imot `keyDeserializer` og `valueDeserializer`.

### Dette gjør `RecordConsumer`

- Etter hver `poll` committer den posisjonen etter siste melding som håndtereren er ferdig med, for hver partisjon.
- Kaster håndtereren en feil, committer `run()` det som er ferdig behandlet, lukker consumeren og kaster feilen videre. En commit som feiler, håndteres på samme måte.
- `stop()` kan kalles fra en annen tråd. Meldingen som er i gang, blir ferdig. Resten av batchen behandles ikke. Det som er behandlet, committes før `run()` returnerer.
- `enable.auto.commit` er alltid `false`. Setter appen den til `true`, kaster `createRecordConsumer` en feil.
- Håndtereren får alle meldinger, også de med `null` som verdi.

### Dette har appen ansvaret for

- Å kjøre `run()` i sin egen tråd eller coroutine. `run()` blokkerer.
- Å kalle `stop()` når poden stopper, for eksempel fra `onShutdown` eller en shutdown-hook.
- Å stoppe poden når `run()` kaster en feil, for eksempel med `rapidsConnection.stop()` eller `exitProcess`. Ellers står appen og ser frisk ut uten å lese noe.
- Å sende ferdig det håndtereren sender, med `send(...).get()` eller `flush()`, før håndtereren returnerer. Lag produceren med `withShutdownHook = false` og lukk den etter at konsumenten har stoppet.
- MDC og metrikker.
- At håndtereren tåler at en melding leses på nytt. Stopper poden midt i en batch, leses meldingene fra siste commit en gang til.

## Utdatert: `KafkaConsumer.poll`

`KafkaConsumer.poll(until, block)` er `@Deprecated`. Den committer ikke og håndterer ikke feil, og med auto-commit hopper den over meldinger når noe feiler. Bruk `RecordConsumer`.
