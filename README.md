# tbd libs

En samling Kotlin-biblioteker som appene til Team SAS bruker. Her ligger blant annet rapids and rivers, Kafka- og databaseoppsett, tokenklienter, klienter mot egne tjenester og hjelpemidler for tester.

## Moduler

| Modul | Hva den gir |
|---|---|
| [rapids-and-rivers](rapids-and-rivers/README.md) | Rapids and rivers på Kafka, med oppstart av appen |
| [rapids-and-rivers-api](rapids-and-rivers-api/README.md) | De grunnleggende typene for rapids and rivers, som `RapidsConnection`, uten Kafka |
| [rapids-and-rivers-test](rapids-and-rivers-test) | `TestRapid` for å teste rivers uten Kafka |
| [kafka](kafka/README.md) | Oppsett av Kafka-konsumenter og -produsenter mot Aiven |
| [kafka-test](kafka-test/README.md) | Kafka-containere som kan deles mellom tester som kjører samtidig |
| [naisful-app](naisful-app/README.md) | Ktor-app med det en Nais-app trenger: helsesjekker, metrikker, logging av kall og feilhåndtering |
| [naisful-test-app](naisful-test-app/README.md) | Hjelp til å teste en naisful-app |
| [naisful-postgres](naisful-postgres/README.md) | JDBC-URL fra miljøvariablene eller hemmelighetene Nais lager |
| [postgres-testdatabaser](postgres-testdatabaser/README.md) | Postgres-databaser som kan deles mellom tester som kjører samtidig |
| [sql-dsl](sql-dsl/README.md) | Små hjelpefunksjoner rundt `java.sql` |
| [jackson](jackson) | Hjelpefunksjoner for å lese datoer, UUID-er og manglende felter fra `JsonNode` |
| [azure-token-client](azure-token-client/README.md) | Klient som henter tokens fra Azure AD |
| [azure-token-client-default](azure-token-client-default/README.md) | Standardoppsett av azure-token-client |
| [access-token-provider-api](access-token-provider-api) | Grensesnitt for å hente access token |
| [access-token-provider-texas](access-token-provider-texas/README.md) | Henter access token fra Texas-sidecaren i Nais |
| [populasjonstilgangskontroll-provider-api](populasjonstilgangskontroll-provider-api) | Grensesnitt for å sjekke om en saksbehandler har tilgang til en person |
| [populasjonstilgangskontroll-provider-tilgangsmaskinen](populasjonstilgangskontroll-provider-tilgangsmaskinen/README.md) | Sjekker tilgang til en person mot Tilgangsmaskinen |
| [person-pseudo-id](person-pseudo-id/README.md) | Lager og slår opp personpseudoider i Valkey |
| [signed-jwt](signed-jwt) | Lager og signerer JWT-er |
| [signed-jwt-issuer-test](signed-jwt-issuer-test) | En falsk tokenutsteder for tester |
| [speed-client](speed-client/README.md) | Klient mot Speed, som slår opp identer og personinfo |
| [spedisjon-client](spedisjon-client/README.md) | Klient mot Spedisjon, som henter meldinger Spedisjon har tatt imot |
| [mock-http-client](mock-http-client/README.md) | Falsk `HttpClient` for tester |
| [result-object](result-object/README.md) | Et `Result`-objekt med sealed interface |
| [retry](retry/README.md) | Prøver en operasjon på nytt med pauser mellom forsøkene |
| [test](test/README.md) | Assertions og testdata for tester |

## Ta i bruk

1. legg til repository i `build.gradle.kts`:

```kotlin
repositories {
    maven("https://github-package-registry-mirror.gc.nav.no/cached/maven-release")
}
```

2. legg inn avhengighet, f.eks.

```kotlin
api("com.github.navikt.tbd-libs:azure-token-client:<version>")
```

## Publisering av pakker

De [publiseres til GitHub](https://github.com/orgs/navikt/packages?repo_name=tbd-libs) automatisk etter et vellykket bygg.

## Lage nye moduler

1. opprett en ny mappe, f.eks. `minmodul`
2. rediger `settings.gradle.kts` og inkluder modulen `minmodul` der
3. opprett `minmodul/build.gradle.kts` som tar i bruk sykepenger-gradle-plugins, og putt evt. avhengigheter der:

```kotlin
plugins {
    id("no.nav.sykepenger.kotlin")
}

dependencies {
    // ...
}
```
4. sørg for at pakkenavnet ditt følger modulnavnet, `com.navikt.tbd_libs.minmodul`
5. pakken blir publisert som `minmodul` som artifactId

# Henvendelser

Spørsmål knyttet til koden eller prosjektet kan stilles som issues her på GitHub.

## For NAV-ansatte

Interne henvendelser kan sendes via Slack i kanalen [#sykepenger-værsågod](https://nav-it.slack.com/archives/C019637N90X).
