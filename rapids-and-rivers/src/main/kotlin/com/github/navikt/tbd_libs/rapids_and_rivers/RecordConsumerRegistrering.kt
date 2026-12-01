package com.github.navikt.tbd_libs.rapids_and_rivers

import com.github.navikt.tbd_libs.kafka.RecordConsumer
import com.github.navikt.tbd_libs.rapids_and_rivers_api.RapidsConnection
import org.slf4j.LoggerFactory
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Kjører [recordConsumer] i en egen tråd fra første gang rapiden er klar, slik at det appen gjør i `onStartup`, er ferdig først.
 * Konsumenten startes bare én gang, også når rapiden blir klar på nytt etter en rebalansering.
 *
 * Feiler konsumenten, stoppes rapiden. Når rapiden stopper, stoppes konsumenten, og [afterStop] kalles etter at den har stoppet.
 * Lukk en egen producer i [afterStop], slik at det håndtereren sender, blir sendt ferdig.
 */
fun RapidsConnection.register(
    recordConsumer: RecordConsumer<*, *>,
    afterStop: () -> Unit = {},
) {
    register(RecordConsumerListener(recordConsumer, afterStop))
}

private class RecordConsumerListener(
    private val recordConsumer: RecordConsumer<*, *>,
    private val afterStop: () -> Unit,
) : RapidsConnection.StatusListener {
    private val startet = AtomicBoolean(false)

    @Volatile
    private var tråd: Thread? = null

    override fun onReady(rapidsConnection: RapidsConnection) {
        if (!startet.compareAndSet(false, true)) return
        tråd =
            thread(name = "record-consumer") {
                try {
                    recordConsumer.run()
                } catch (err: Throwable) {
                    log.error("Konsumenten feilet. Stopper rapiden, slik at poden starter på nytt", err)
                    rapidsConnection.stop()
                }
            }
    }

    override fun onShutdown(rapidsConnection: RapidsConnection) {
        recordConsumer.stop()
        tråd?.join()
        afterStop()
    }

    private companion object {
        private val log = LoggerFactory.getLogger(RecordConsumerListener::class.java)
    }
}
