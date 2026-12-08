# Payments API

API para iniciar y consultar transacciones financieras de pago (tarjeta, transferencia bancaria y P2P),
con idempotencia, consistencia transaccional, procesamiento asíncrono con compensación, cuentas multimoneda
con conversión y notificaciones de cada cambio de estado en tiempo real (SSE).

**Stack:** Java 17 · Spring Boot 4.1 · PostgreSQL 16 · Redis 7 · Kafka 4.3 (KRaft) · Resilience4j · Flyway ·
WireMock

**Contenido:** [Levantar todo](#levantar-todo) · [Arquitectura](#arquitectura) · [Cómo escala](#cómo-escala) · [Probar la API](#probar-la-api) ·
[Servicios](#servicios) · [Tests](#tests) · [Decisiones técnicas](#decisiones-técnicas) ·
[Librerías](#librerías-y-por-qué) · [Rendimiento](#rendimiento-del-historial-medido) ·
[Límites conocidos](#límites-conocidos-y-próximos-pasos) · [Cómo se cubre el enunciado](#cómo-se-cubre-el-enunciado)

## Requisitos

- Docker y Docker Compose. Alcanza para levantar y probar todo.
- Para compilar o correr los tests fuera de Docker: JDK 17 o superior. No hace falta instalar Maven
  (el proyecto trae el Maven Wrapper, `./mvnw`).

## Levantar todo

```bash
# Opcional: el compose ya tiene valores por defecto
cp .env.example .env

docker compose up -d
```

Levanta la infraestructura y la API. La primera vez descarga imágenes y compila la app, y puede tardar
unos minutos. Cuando `docker compose ps` muestra `app` como `healthy`, la API está lista en
http://localhost:8080.

**Para probarla desde el navegador, abrir la consola web en http://localhost:3000.** Ahí se elige un usuario,
se crean pagos con los ejemplos del enunciado o con escenarios de falla de un clic, y se ve el historial y cada
cambio de estado en vivo. Más detalles en [Con la consola web](#con-la-consola-web).

## Arquitectura

Un **monolito modular** con arquitectura hexagonal: un solo deployable que se puede correr en N instancias detrás
de un balanceador. Cada instancia cumple cuatro roles, y Kafka reparte el trabajo entre ellas.

```mermaid
flowchart TB
    FE["Frontend / Cliente"]
    LB["Load Balancer"]

    subgraph APP["Payments API · instancias 1..N (Spring Boot)"]
        direction TB
        subgraph ROLES["Roles dentro de cada instancia"]
            direction LR
            API["① API REST<br/>DTO por tipo · validación<br/>Idempotency-Key · ProblemDetail"]
            RELAY["② Outbox Relay<br/>cada 500 ms<br/>FOR UPDATE SKIP LOCKED"]
            PROC["③ Processor<br/>grupo compartido<br/>PaymentSaga"]
            NOTIF["④ Notifier<br/>un grupo por instancia<br/>conexiones SSE en memoria"]
        end
        CORE["application: casos de uso · PaymentSaga · PaymentProcessor (Card | Bank | P2P)<br/>domain: Transaction · Money · FxQuote · máquina de estados<br/>puertos: repositorios · Ledger · CardNetwork · BankNetwork · ExchangeRateProvider"]
    end

    PG[("PostgreSQL · fuente de verdad<br/>transactions · idempotency_keys · outbox<br/>transaction_steps · accounts · ledger_entries · fx_rates")]
    RD[("Redis · atajo<br/>keys de idempotencia completadas (TTL 24 h)")]
    KF{{"Kafka · 6 particiones · key = id de la transacción<br/>transactions.created<br/>transactions.status-changed<br/>transactions.created.DLT"}}
    GW["Redes externas (WireMock)<br/>Tarjetas: authorize · capture · void<br/>Red bancaria: send<br/>Resilience4j: circuit breaker"]

    FE -- "POST + Idempotency-Key / GET" --> LB
    LB --> API
    NOTIF -. "SSE: cambios de estado" .-> FE

    API --> CORE
    PROC --> CORE
    CORE --> PG
    CORE --> RD
    CORE --> GW
    RELAY -- "lee el outbox" --> PG
    RELAY -- "publica" --> KF
    KF -- "transactions.created" --> PROC
    KF -- "transactions.status-changed" --> NOTIF
```

| Pieza | Qué hace |
|---|---|
| **API REST** | Valida, aplica la idempotencia, guarda el pago y responde `202 Accepted` sin esperar el procesamiento. Un mapper traduce entre el JSON de cada tipo (el del enunciado) y el modelo interno unificado. |
| **Outbox Relay** | Publica en Kafka los eventos guardados en la tabla `outbox`. Con `SKIP LOCKED`, varias instancias publican en paralelo sin duplicar. |
| **Processor** | Consume `transactions.created`. Todas las instancias están en **un mismo grupo**, así cada pago lo procesa una sola. Ejecuta la saga. |
| **Notifier** | Consume `transactions.status-changed` con **un grupo por instancia** (broadcast) y avisa por SSE a los usuarios conectados a esa instancia. |
| **PostgreSQL** | Fuente de verdad: transacciones, keys de idempotencia, outbox, pasos de la saga, cuentas, movimientos y tasas. Esquema versionado con Flyway. |
| **Redis** | Atajo: responde los reintentos de keys ya completadas sin tocar la base. Si se cae, todo sigue funcionando con PostgreSQL. |
| **Kafka** | Desacopla la recepción del procesamiento, reparte la carga entre instancias y conserva el orden por transacción (la key del mensaje es su id). |
| **Redes externas** | La red de tarjetas y la bancaria son de terceros: se simulan con WireMock y se llaman por HTTP con timeouts y un circuit breaker por red. |
| **Ledger** | Interno: los saldos de la plataforma (`accounts`) y cada movimiento (`ledger_entries`), detrás del puerto `Ledger`. |

**Capas del código** (`src/main/java/com/challenge/payments`). Las dependencias apuntan hacia adentro:

| Paquete | Contenido | Depende de |
|---|---|---|
| `domain` | Modelo (`Transaction`, `Money`, `FxQuote`, estados), eventos, errores de negocio y **puertos** (interfaces) | nada: Java puro, sin Spring |
| `application` | Casos de uso, la saga, los procesadores por tipo y la conversión de monedas | `domain` |
| `api` | Controllers, DTOs, mapper, manejo de errores y SSE | `application`, `domain` |
| `infrastructure` | Adaptadores de los puertos (JPA, Redis, clientes HTTP, ledger, tasas) y los listeners de Kafka, que son una entrada más como los controllers | `domain`; los listeners, `application` |

**Agregar un medio de pago nuevo** es agregar un `PaymentProcessor` con sus pasos y compensaciones, su DTO y su
mapeo. La saga, el outbox, la idempotencia y el historial no cambian.

## Cómo escala

Para atender más carga se suman instancias de la misma imagen detrás del balanceador. Ninguna instancia guarda
estado que otra necesite: el estado vive en PostgreSQL, Redis y Kafka.

| Pieza | Cómo se reparte entre instancias | Qué la limita |
|---|---|---|
| **API REST** | Cualquier instancia atiende cualquier request. La idempotencia la resuelve la clave primaria en PostgreSQL, no la memoria de una instancia. | Las conexiones a PostgreSQL. |
| **Outbox Relay** | Todas las instancias publican a la vez: `SKIP LOCKED` hace que cada una tome un lote distinto, sin esperar a las otras. | Un lote de 100 eventos cada 500 ms por instancia; si el lote viene lleno, sigue sin esperar. |
| **Processor** | Kafka reparte las 6 particiones de `transactions.created` entre las instancias del grupo (3 hilos por instancia). Todos los eventos de una transacción van a la misma partición, así que se procesan en orden. | Hasta 6 procesadores en paralelo: para más, se suman particiones. |
| **Notifier (SSE)** | Cada instancia recibe todos los cambios y avisa a las conexiones que tiene, sin sticky session. Una conexión abierta no ocupa un hilo del servidor. | Cada instancia lee todos los cambios, aunque no tenga al usuario (ver límites). |
| **Llamadas externas** | Fuera de las transacciones de la base: una red lenta no deja conexiones tomadas. El circuit breaker corta las llamadas a una red caída. | El circuito es por instancia y por red. |

**Separar la API del procesamiento.** Los roles ya están aislados y se apagan con una propiedad
(`payments.processor.enabled`, `payments.outbox.relay.enabled`, `payments.notifier.enabled`). Con la misma imagen
se pueden desplegar instancias que solo atienden HTTP y otras que solo procesan pagos, y escalar cada grupo por
separado, sin cambiar código.

**El cuello de botella es PostgreSQL**, porque todas las instancias escriben ahí. Lo que ya está hecho para
cuidarlo:
- Las transacciones de la base son cortas: nunca esperan a una red externa.
- El débito es un único `UPDATE` condicionado, sin locks explícitos.
- Los reintentos de un `POST` los responde Redis sin abrir una transacción.
- El historial usa índices (medido con 200.000 filas, ver [Rendimiento](#rendimiento-del-historial-medido)).

Próximos pasos si crece: réplicas de lectura para `GET` y el historial, paginación por cursor, y particionar
`transactions` por fecha.

## Probar la API

### Con Postman

Importar [`postman/payments-api.postman_collection.json`](postman/payments-api.postman_collection.json)
(Import → archivo). Tiene los casos organizados en carpetas: los tres ejemplos del enunciado, consulta
de estado, idempotencia, validaciones, historial, fallas con compensación, multimoneda, tiempo real (SSE) y banco
caído. Cada request trae su descripción y tests que verifican la respuesta.

- La URL está en la variable `baseUrl` (por defecto `http://localhost:8080`).
- Los `POST` usan una `Idempotency-Key` nueva en cada envío (`{{$guid}}`), y los ids creados se guardan en
  variables para las consultas siguientes.
- Las carpetas 0 a 7 se pueden correr enteras con el **Collection Runner**. La 8 (SSE) se ejecuta a mano porque
  el stream queda abierto, y la 9 (banco caído) tarda alrededor de un minuto.

### Con la consola web

Abrí http://localhost:3000: una página sencilla (en `frontend/`, sin build) para probar todo desde el navegador.

- Elegís el usuario (113411, 113412 o 999999) y queda conectado a su stream SSE.
- Creás pagos con el JSON del enunciado (editable). La `Idempotency-Key` se genera sola, y con
  **"Reintentar con la misma key"** se ve el replay.
- Los **escenarios** crean con un clic los casos de falla: tarjeta rechazada, captura rechazada, cuenta
  inexistente, P2P a cuenta bloqueada, fondos insuficientes, pago en libras y moneda sin cotización.
- El **historial** tiene los filtros del endpoint y el estado de cada fila cambia solo, en vivo.
- Con una pestaña en 113411 y otra en 113412 se ve un P2P desde los dos lados.

La sirve un nginx que también reenvía `/api` a la app: el navegador ve un solo origen (sin CORS) y el
buffering está apagado para que los eventos SSE lleguen apenas se generan.

### Endpoints

| Método | Ruta | Descripción | Respuestas |
|---|---|---|---|
| `POST` | `/api/v1/transactions` | Inicia un pago. Header `Idempotency-Key` obligatorio | `202` · `400` · `422` |
| `GET` | `/api/v1/transactions/{id}` | Consulta una transacción y su estado | `200` · `404` |
| `GET` | `/api/v1/users/{user_id}/transactions` | Historial de un usuario con búsqueda, filtros, orden y paginación | `200` · `400` |
| `GET` | `/api/v1/users/{user_id}/transactions/stream` | Cambios de estado en tiempo real (Server-Sent Events) | `200` (`text/event-stream`) |

El `POST` responde **`202 Accepted`**: el pago queda registrado en `PENDING` y se procesa después.
El header `Location` indica dónde consultarlo.

### Cómo se procesa un pago

```mermaid
sequenceDiagram
    autonumber
    actor C as Cliente
    participant API as API REST
    participant R as Redis
    participant DB as PostgreSQL
    participant RL as Outbox Relay
    participant K as Kafka
    participant P as Processor (saga)
    participant G as Red externa / Ledger
    participant N as Notifier (todas)

    C->>API: POST /transactions + Idempotency-Key
    API->>R: GET key
    alt key completada (mismo body)
        R-->>API: transacción original
        API-->>C: 202 (misma transacción)
    else key nueva o Redis caído
        API->>DB: BEGIN · transactions (PENDING) · idempotency_keys (PK) · outbox · COMMIT
        API->>R: SET key (hash + id) EX 24h
        API-->>C: 202 Accepted {id, PENDING}
    end

    RL->>DB: SELECT outbox FOR UPDATE SKIP LOCKED
    RL->>K: publish transactions.created
    RL->>DB: marcar enviado
    K->>P: evento (una sola instancia del grupo)
    P->>DB: PROCESSING (si ya terminó, no hace nada)
    P->>G: paso 1 (se anota en transaction_steps)
    alt todo OK
        P->>G: paso 2
        P->>DB: COMPLETED + outbox
    else se rechaza el paso 1
        P->>DB: FAILED + outbox
    else se rechaza el paso 2
        P->>DB: COMPENSATING + outbox
        P->>G: deshacer el paso 1 (void / refund)
        P->>DB: REVERSED + outbox
    end

    RL->>K: publish transactions.status-changed
    K->>N: evento (broadcast a todas las instancias)
    N-->>C: SSE: nuevo estado (lo envía la instancia que tiene al usuario)
```

1. El `POST` guarda el pago en `PENDING`, su `Idempotency-Key` y el evento `TransactionCreated` en el outbox,
   en una sola transacción de PostgreSQL, y responde `202`.
2. El relay del outbox publica el evento en `transactions.created` (cada 500 ms, con `FOR UPDATE SKIP LOCKED`).
3. Un consumer del grupo `payments-processor` lo recibe (una sola instancia por evento) y corre la saga.
   Si Kafka entrega el evento dos veces, la saga no repite nada: una transacción terminada se ignora y un paso
   ya anotado no se vuelve a ejecutar (por eso no hace falta una inbox).
4. La saga ejecuta los pasos del tipo de pago y anota cada uno en `transaction_steps`. Si un paso posterior se
   rechaza, deshace los anteriores en orden inverso.
5. Cada cambio de estado se guarda con un evento en el outbox y se publica en `transactions.status-changed`.
6. Cada instancia lee ese topic con su propio grupo y avisa por SSE a los usuarios que tiene conectados
   (ver [Tiempo real](#tiempo-real-sse)).

| Tipo | Pasos | Si falla el segundo paso |
|---|---|---|
| Tarjeta | autorizar → capturar | se anula la autorización (`void`) |
| Transferencia | debitar al usuario → enviar a la red bancaria | se devuelve el débito (`refund`) |
| P2P | debitar al emisor → acreditar al receptor | se devuelve el débito (`refund`) |

**Estados.** El dominio valida cada transición (una transacción `COMPLETED` nunca vuelve a `PROCESSING`) y cada
cambio se guarda junto con su evento en el outbox.

```mermaid
stateDiagram-v2
    [*] --> PENDING: POST aceptado (202)
    PENDING --> PROCESSING: la saga toma el pago
    PROCESSING --> COMPLETED: todos los pasos aprobados
    PROCESSING --> FAILED: se rechaza un paso y no hay nada que deshacer
    PROCESSING --> COMPENSATING: se rechaza un paso y hay algo que deshacer
    COMPENSATING --> REVERSED: todo lo hecho quedó deshecho
    COMPENSATING --> COMPENSATION_FAILED: la compensación se rechaza o no responde
    COMPLETED --> [*]
    FAILED --> [*]
    REVERSED --> [*]
    COMPENSATION_FAILED --> [*]: revisión manual
```

| Estado | Qué le dice al cliente |
|---|---|
| `PENDING` | Aceptado, todavía no se procesó |
| `PROCESSING` | Se están ejecutando los pasos |
| `COMPLETED` | El pago se hizo |
| `FAILED` | No se hizo y no se tocó nada |
| `COMPENSATING` | Falló a mitad de camino y se está deshaciendo |
| `REVERSED` | No se hizo y lo que se había movido ya volvió |
| `COMPENSATION_FAILED` | Quedó a medias: requiere revisión manual |

`PENDING` y `COMPLETED` son los del enunciado. Los demás existen porque sin ellos el frontend no podría explicar
qué pasó con la plata en un pago fallido o compensado. Si se agotan los reintentos porque un sistema no responde,
la saga se da por vencida y termina en `FAILED`, `REVERSED` o `COMPENSATION_FAILED` por estos mismos caminos.

**Errores temporales.** Un rechazo no se reintenta. Un sistema que no responde (5xx o timeout) se reintenta en
un solo lugar: el consumer vuelve a correr la saga con espera creciente (1 s, 2 s, 4 s… hasta 30 s), y como los
pasos ya anotados se saltean, solo se repite el que falló. Un circuit breaker por red corta las llamadas mientras
una red está caída. Si se agotan los reintentos, el mensaje va a `transactions.created.DLT` y la saga deshace lo
que ya se había hecho.

### Cuentas y multimoneda

Los usuarios tienen cuentas **solo en pesos (ARS) y dólares (USD)** (`accounts`), con saldo real; la base lo
exige con un `CHECK`. Los pagos se aceptan en cualquier moneda con cotización (EUR, GBP, BRL, JPY...): lo que no es
ARS ni USD se convierte. Transferencia y P2P debitan de una cuenta del usuario; la tarjeta no, porque la plata está
en el banco emisor y la conversión la hace la red de tarjetas.

- Si el usuario tiene cuenta en la moneda del pago (ARS o USD), se debita de ahí, sin conversión.
- Si no, se debita de su **cuenta principal**, convertido con una cotización que se **congela al crear el pago**:
  el débito y una eventual devolución usan ese mismo monto, aunque la tasa cambie después. Un reintento con la
  misma `Idempotency-Key` devuelve la cotización original.
- En un P2P, el receptor cobra en su cuenta de la moneda del pago si la tiene; si no (un pago en EUR, o en USD a
  alguien que solo tiene pesos), lo cobra **convertido a su cuenta principal**. Esa tasa se toma al acreditar y no
  se congela: el crédito es el último paso, nunca se devuelve, y el ledger lo anota una sola vez por referencia
  (un reintento no cambia lo acreditado).
- Las tasas se guardan solo contra USD (`fx_rates`) y las demás se calculan (inversa o cruzada por USD), con
  los decimales de cada moneda y redondeo bancario (`HALF_EVEN`). Se leen de PostgreSQL (`fx_rates`).
- Si no hay tasa para una moneda, el pago se rechaza con `422`. Las tasas son una tabla fija de ejemplo; en
  producción las actualizaría un proveedor real de cotizaciones.

Cuando hay conversión, la respuesta suma un bloque `fx` (los campos del enunciado no cambian). `rate` es la tasa
aplicada: `charged_amount = amount × rate`, redondeado a los decimales de la moneda de la cuenta.

```json
{
  "type": "P2P",
  "sender_id": "113411",
  "recipient_id": "113412",
  "amount": 100,
  "currency": "GBP",
  "status": "PENDING",
  "fx": {
    "charged_amount": 126.58,
    "charged_currency": "USD",
    "rate": 1.26582278481,
    "rate_published_at": "2026-12-08T05:48:53Z"
  }
}
```

Datos de ejemplo:

| Usuario | Cuentas |
|---|---|
| `113411` | USD 1.000.000 (principal) · ARS 500.000.000 |
| `113412` | ARS 500.000 (principal) · USD 100 |
| `999999` | USD, **bloqueada** |

Tasas de ejemplo (por 1 USD): ARS 970,50 · EUR 0,92 · GBP 0,79 · BRL 5,65 · JPY 151,20.

Cómo se cobra y se acredita cada caso:

| Pago | Se cobra de | El receptor recibe |
|---|---|---|
| Transferencia 250 EUR de 113411 (ejemplo 9.2) | 271,74 USD (cuenta principal, bloque `fx`) | — |
| P2P 50 USD de 113411 a 113412 (ejemplo 9.3) | 50 USD | 50 USD |
| P2P 50.000 ARS de 113411 a 113412 | 50.000 ARS | 50.000 ARS |
| P2P 100 GBP de 113411 a 113412 | 126,58 USD (bloque `fx`) | 122.848,10 ARS (su cuenta principal) |

### Escenarios simulados

Las redes de tarjetas y bancaria son sistemas de terceros, simulados con WireMock (reglas en `wiremock/mappings`).
Los saldos son reales, con las cuentas de ejemplo. Estos datos fuerzan cada caso:

| Dato | Resultado |
|---|---|
| Datos normales (los del enunciado) | `COMPLETED` |
| `card_id` que empieza con `1111` | autorización rechazada → `FAILED` |
| `card_id` que empieza con `0000` | captura rechazada → anulación → `REVERSED` |
| P2P con `recipient_id` `999999` | crédito rechazado → devolución → `REVERSED` |
| Transferencia o P2P por más del saldo (por ejemplo, 900.000 USD desde `113412`) | débito rechazado (fondos insuficientes) → `FAILED` |
| Transferencia o P2P de un usuario sin cuentas | débito rechazado (cuenta inexistente) → `FAILED` |
| Moneda sin cotización (por ejemplo, `CHF`) en transferencia o P2P | `422` al crear el pago |
| `recipient_account` que empieza con `XX` | cuenta inexistente → devolución → `REVERSED` |
| `bank_code` `BANKDOWN` (503) o `BANKSLOW` (tarda 5 s) | reintentos agotados → DLT → devolución → `REVERSED` |

### Ejemplos

**Pago con tarjeta**

```bash
curl -i -X POST http://localhost:8080/api/v1/transactions \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 7f3a9c2e-0001' \
  -d '{
        "type": "CARD",
        "card_id": "43211234",
        "user_id": "113411",
        "amount": 100,
        "currency": "USD",
        "merchant": { "name": "Amazon", "merchant_id": "12309" },
        "mcc_code": 5411
      }'
```

```json
{
  "type": "CARD",
  "payment_id": "1cc75b3f-25a0-4eb6-8cd2-952d29cb6dd7",
  "card_id": "43211234",
  "user_id": "113411",
  "amount": 100,
  "currency": "USD",
  "status": "PENDING",
  "created_at": "2026-12-08T00:42:59Z",
  "merchant": { "name": "Amazon", "merchant_id": "12309" },
  "mcc_code": 5411
}
```

**Transferencia bancaria**

```bash
curl -i -X POST http://localhost:8080/api/v1/transactions \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 7f3a9c2e-0002' \
  -d '{
        "type": "BANK_TRANSFER",
        "user_id": "113411",
        "amount": 250,
        "currency": "EUR",
        "bank_code": "BANK123",
        "recipient_account": "DE89370400440532013000"
      }'
```

**Transferencia P2P**

```bash
curl -i -X POST http://localhost:8080/api/v1/transactions \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 7f3a9c2e-0003' \
  -d '{
        "type": "P2P",
        "sender_id": "113411",
        "recipient_id": "113412",
        "amount": 50,
        "currency": "USD",
        "note": "Cena en restaurante"
      }'
```

**Consultar el estado**

```bash
curl http://localhost:8080/api/v1/transactions/{id}
```

Cada tipo responde con el formato de su ejemplo en el enunciado (`payment_id`, `transaction_id` o
`transfer_id`, en snake_case), más el campo `type`.

### Historial de un usuario

```bash
curl 'http://localhost:8080/api/v1/users/113411/transactions?type=P2P&q=restaurante&sort=amount,desc&size=10'
```

```json
{
  "content": [
    { "type": "P2P", "transfer_id": "…", "sender_id": "113411", "recipient_id": "113412", "amount": 50, "…": "…" }
  ],
  "page": 0,
  "size": 10,
  "total_elements": 1,
  "total_pages": 1
}
```

Incluye las transacciones del usuario y los P2P que **recibió**: un P2P aparece en el historial del emisor
y en el del receptor. Cada elemento tiene el formato de su tipo.

| Parámetro | Ejemplo | Descripción |
|---|---|---|
| `type` | `type=CARD&type=P2P` o `type=CARD,P2P` | `CARD`, `BANK_TRANSFER`, `P2P` |
| `status` | `status=COMPLETED` | `PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`, `COMPENSATING`, `REVERSED`, `COMPENSATION_FAILED` |
| `currency` | `currency=USD,EUR` | Código ISO 4217 |
| `from`, `to` | `from=2024-10-01T00:00:00Z` | Rango de `created_at` (ISO-8601, ambos extremos incluidos) |
| `min_amount`, `max_amount` | `min_amount=10` | Rango de monto, en la moneda de cada transacción |
| `q` | `q=restaurante` | Busca, sin distinguir mayúsculas, en la nota, el comercio, el banco y la cuenta destino |
| `sort` | `sort=amount,asc` | `created_at`, `amount` o `status`, con `asc` o `desc`. Por defecto `created_at,desc` |
| `page`, `size` | `page=0&size=20` | Página desde 0; tamaño de 1 a 100 (por defecto 20) |

Un parámetro desconocido (por ejemplo, `staus`) responde `400`, en lugar de ignorarse y devolver el
historial sin filtrar.

### Tiempo real (SSE)

```bash
curl -N http://localhost:8080/api/v1/users/113411/transactions/stream
```

Deja abierta la conexión y recibe cada cambio de estado de las transacciones del usuario, incluidos los P2P
que **recibe**. Desde otra terminal, creá un pago (por ejemplo, el P2P del enunciado) y se ven llegar los eventos:

```text
event:connected
data:{"user_id":"113411"}

id:5b0c…
event:status-changed
data:{"event_id":"5b0c…","transaction_id":"…","type":"P2P","user_id":"113411","counterparty_id":"113412","previous_status":"PENDING","status":"PROCESSING","occurred_at":"…"}

id:9e41…
event:status-changed
data:{"event_id":"9e41…","transaction_id":"…","type":"P2P","user_id":"113411","counterparty_id":"113412","previous_status":"PROCESSING","status":"COMPLETED","occurred_at":"…"}
```

En el navegador alcanza con `new EventSource('/api/v1/users/113411/transactions/stream')`.

- **Varias pestañas o dispositivos:** cada conexión recibe los avisos.
- **Cualquier instancia:** cada instancia recibe todos los cambios (un grupo de Kafka por instancia) y avisa a
  las conexiones que tiene. No hace falta sticky session.
- **Heartbeat:** cada 15 s llega un comentario (`:ping`) para que proxies y balanceadores no corten la conexión.
- **Reconexión:** la conexión dura 30 minutos; el navegador se reconecta solo.
- **Mejor esfuerzo:** si el usuario no está conectado, el aviso se pierde, pero el estado siempre se puede
  consultar con `GET`. El frontend carga el historial con `GET` y recibe las novedades por SSE. El `id` de
  cada evento es el `event_id`, para descartar un aviso repetido.

### Idempotencia

- Cada intento de pago lleva un `Idempotency-Key` único, generado por el cliente (por ejemplo, un UUID).
- Un reintento con la **misma key y el mismo pedido** devuelve la transacción original, con el header
  `Idempotent-Replayed: true`. No se crea un pago nuevo.
- La **misma key con otro pedido** (otro monto, otro destino) responde `422`.
- Si llegan **dos requests simultáneos** con la misma key, la clave primaria de `idempotency_keys` deja pasar
  uno; el otro devuelve la transacción del ganador.
- **Redis es solo un atajo:** guarda las keys ya completadas 24 h y responde los reintentos sin abrir una
  transacción. Si Redis no responde, todo sigue funcionando contra PostgreSQL.

### Errores

Todos los errores siguen el formato RFC 7807 (`application/problem+json`):

```json
{
  "type": "https://api.payments.example/errors/validation",
  "title": "Invalid request",
  "status": 400,
  "detail": "2 fields are invalid",
  "instance": "/api/v1/transactions",
  "errors": [
    { "field": "card_id", "message": "must not be blank" },
    { "field": "currency", "message": "must be an ISO 4217 code (e.g. USD)" }
  ]
}
```

| Status | Cuándo |
|---|---|
| `400` | Campos inválidos, JSON mal formado, `type` o campo desconocido, falta `Idempotency-Key`, regla de negocio violada, parámetro del historial inválido o desconocido |
| `404` | La transacción no existe |
| `422` | La `Idempotency-Key` ya se usó con otro pedido, o no hay cotización vigente para convertir el pago (`exchange-rate-not-available`) |
| `500` | Error interno (mensaje genérico; el detalle queda en el log) |

## Servicios

| Servicio | Puerto en el host | Datos de acceso |
|---|---|---|
| Payments API | `8080` | http://localhost:8080 · health: `/actuator/health` |
| Consola web (nginx) | `3000` | http://localhost:3000 · reenvía `/api` a la app |
| PostgreSQL 16 | `5432` | base `payments` · usuario `payments` · contraseña `payments` |
| Redis 7 | `6379` | sin contraseña |
| Kafka 4.3 (KRaft) | `9092` | desde contenedores: `kafka:29092` |
| Kafka UI | `8085` | http://localhost:8085 · eventos, consumer groups y la DLT |
| WireMock | `8089` | redes de tarjetas y bancaria simuladas · requests recibidos: `/__admin/requests` |

Topics creados al iniciar (6 particiones cada uno): `transactions.created`, `transactions.status-changed`
y `transactions.created.DLT`.

## Tests

```bash
./mvnw test
```

Son tests unitarios y no necesitan Docker: cubren el dominio (`Money`, conversión de monedas, estados y
transiciones de la transacción), el contrato JSON (comparado con los ejemplos del enunciado), la capa web
(`@WebMvcTest`: validaciones, errores e `Idempotency-Key`), el caso de uso, la saga y los procesadores de pago.
El flujo completo con PostgreSQL, Kafka, Redis y WireMock reales se prueba levantando el entorno con
`docker compose` y usando la colección de Postman o la consola web.

## Desarrollo local (sin la app en Docker)

```bash
docker compose up -d postgres redis kafka kafka-init kafka-ui wiremock
./mvnw spring-boot:run
```

La configuración por defecto apunta a `localhost`, así que no hace falta definir variables de entorno.

## Verificar la infraestructura

```bash
# Estado: app, postgres, redis y kafka "healthy"; kafka-init "Exited (0)"; kafka-ui "Up"
docker compose ps -a

# PostgreSQL
docker compose exec postgres psql -U payments -d payments -c 'select version()'

# Redis (responde PONG)
docker compose exec redis redis-cli ping

# Topics de Kafka
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:29092 --list
```

## Apagar

```bash
docker compose down      # detiene los contenedores y conserva los datos
docker compose down -v   # además borra los volúmenes (datos de Postgres y Kafka)
```

## Decisiones técnicas

| Decisión | Por qué | Trade-off |
|---|---|---|
| **Contrato del enunciado + modelo unificado** | La API recibe y devuelve cada tipo con los campos exactos de los ejemplos (`payment_id`, `transaction_id`, `transfer_id`, snake_case), más un campo `type`. Por dentro, una sola entidad `Transaction` simplifica el historial, los filtros y la saga. | Un mapper por tipo entre el contrato y el modelo. |
| **Monolito modular hexagonal** | Un solo deployable, simple de correr y de escalar horizontalmente. El dominio es Java puro y se testea sin Spring. | API y procesamiento comparten recursos; se pueden separar en dos deployables porque los roles ya están aislados (el relay, el processor y el notifier se apagan cada uno con una propiedad). |
| **Hasta dónde llega Spring** | `domain` no conoce Spring (tiene su propia paginación). `application` sí lo usa (`@Service`, `TransactionTemplate`), porque decidir qué se guarda junto en una transacción es parte del caso de uso. | Cambiar de framework toca la capa de aplicación, no el dominio. |
| **Todo el acceso a la base con JPA** | Una sola forma de leer y escribir: entidad + repositorio de Spring Data + adaptador. Lo concurrente queda a la vista en el repositorio: el débito es un `UPDATE … WHERE balance >= :amount` y el relay pide `@Lock(PESSIMISTIC_WRITE)` con `lock.timeout = -2`, que Hibernate traduce a `FOR NO KEY UPDATE … SKIP LOCKED`. | El `SKIP LOCKED` depende de una pista de Hibernate en vez de estar escrito en SQL. |
| **Outbox** | No hay transacción atómica entre PostgreSQL y Kafka. Guardando el evento en la misma transacción que el pago, nunca queda un pago sin su evento ni un evento sin su pago. | Polling cada 500 ms. Alternativa: CDC con Debezium. |
| **`FOR UPDATE SKIP LOCKED` en el relay** | Varias instancias toman lotes distintos sin bloquearse ni duplicar. | Si una instancia cae entre publicar y confirmar, el evento se reenvía; lo absorbe la saga, que es idempotente. |
| **Kafka** | Un grupo compartido reparte el procesamiento; un grupo por instancia hace broadcast para SSE. Orden por partición (key = id de la transacción), replay y alto throughput. | Más infraestructura para operar. Kafka solo aparece en `infrastructure/messaging`: cambiar de broker es reescribir esos adaptadores. |
| **Idempotencia en capas** | **Entrada:** `Idempotency-Key` con clave primaria `(user_id, idempotency_key)` en PostgreSQL, en la misma transacción que el pago, más un hash del body; Redis como atajo. **Procesamiento:** la saga ignora transacciones terminadas y no repite pasos anotados. **Sistemas externos:** la referencia `transacción:paso` viaja como `Idempotency-Key` y es la clave primaria de cada movimiento del ledger. | Las keys de PostgreSQL no se purgan (haría falta un job de limpieza). |
| **Saga orquestada** | Los pasos ocurren en sistemas distintos y no hay una transacción que los abarque. Un orquestador (`PaymentSaga`) concentra el flujo y las compensaciones en un solo lugar. | Más acoplada que la coreografía, pero mucho más fácil de seguir y testear. |
| **Strategy (`PaymentProcessor`)** | Cada tipo declara sus pasos y compensaciones. Un medio de pago nuevo es una clase nueva, sin tocar la saga. | — |
| **Cuaderno de la saga (`transaction_steps`)** | Cada paso se anota con su resultado y su referencia. Al reprocesar, los pasos anotados se saltean: nunca se autoriza ni se debita dos veces. Por eso no hace falta una inbox. | Una fila por paso. Un consumidor futuro con efectos no idempotentes (por ejemplo, mandar un mail) sí necesitaría inbox. |
| **Llamadas externas fuera de las transacciones de la base** | Una red lenta no deja conexiones de la base tomadas. Si la app cae entre la respuesta y la anotación, el paso se repite con la misma referencia y la red devuelve la misma respuesta. | Exige que las redes externas sean idempotentes por referencia. |
| **Reintentos en un solo lugar + circuit breaker** | Un sistema que no responde se reintenta solo en el consumer: sumar reintentos en el adaptador multiplicaría las llamadas (3 por cada vuelta del consumer). El adaptador solo tiene timeouts y un circuit breaker por red (Resilience4j), para fallar rápido cuando una red está caída en vez de ocupar hilos esperando timeouts. | El primer reintento tarda 1 s en vez de 200 ms. El circuito es por red, no por banco (ver límites). |
| **Reintentos del consumer, DLT y "darse por vencido"** | Espera creciente (1 s, 2 s, 4 s… hasta 30 s). Al agotarse, el mensaje va a `transactions.created.DLT` con la causa en los headers y la saga deshace lo hecho: ningún pago queda colgado en `PROCESSING`. El mensaje queda en la DLT aunque la saga haya cerrado el pago: es el registro de qué pagos se dieron por vencidos y por qué, y la base para alertas. | Reintentos bloqueantes por partición (ver límites). |
| **`Money` con `BigDecimal`** | ISO 4217, con los decimales de cada moneda y redondeo bancario (`HALF_EVEN`), que no sesga al acumular operaciones. Nunca `double`. | — |
| **Cotización congelada** | Se calcula al crear el pago y se guarda con él: el débito, la devolución y un reintento del `POST` usan el mismo monto aunque la tasa cambie. | — |
| **Tasas contra USD como pivote** | Se guardan N tasas en lugar de N²; inversas y cruzadas se calculan. Están detrás de un puerto (`ExchangeRateProvider`): cambiar a un proveedor real es otro adaptador. | La tabla es fija y no vence (ver límites). |
| **Cuentas solo en ARS y USD; tarjeta sin conversión** | Los pagos se aceptan en cualquier moneda con cotización, pero las cuentas son solo en pesos y dólares (`CHECK` en la base). Transferencia y P2P debitan la cuenta en la moneda del pago o, si no existe, la principal convertida. El receptor de un P2P cobra en su cuenta de esa moneda o, si no la tiene, convertido a su principal. La tarjeta no pasa por el ledger: la plata está en el banco emisor y convierte la red. | La tasa del receptor se toma al acreditar y no se congela: es el último paso y nunca se devuelve; el monto acreditado queda en `ledger_entries`. |
| **Ledger con débito condicionado** | Un único `UPDATE … WHERE balance >= monto` resuelve la concurrencia sin locks explícitos; el `CHECK (balance >= 0)` es la última barrera. Cada movimiento (también los rechazos) se anota con su referencia como clave primaria: un reintento recibe la misma respuesta. | Los movimientos nunca se borran. |
| **SSE con broadcast** | HTTP estándar, unidireccional, con reconexión automática del navegador. Cada instancia guarda sus conexiones en memoria y recibe todos los cambios: avisa la que tiene al usuario, sin sticky sessions. | Con muchas instancias conviene enrutar (ver límites). |
| **Notificación de mejor esfuerzo** | El estado vive en PostgreSQL y siempre se puede consultar con `GET`. El notifier arranca en `latest`, sin reintentos ni DLT. | Un aviso que llega con el cliente desconectado se pierde; al reconectar, el frontend vuelve a pedir el estado. |

## Librerías y por qué

| Librería | Para qué | Por qué esta |
|---|---|---|
| `spring-boot-starter-webmvc` | API REST, SSE (`SseEmitter`), `RestClient` hacia las redes externas y JSON con Jackson | Es la base de Spring Boot. MVC con hilos en lugar de WebFlux: el código es imperativo y más fácil de seguir; SSE no necesita programación reactiva. |
| `spring-boot-starter-validation` | Validar los DTOs (`@NotBlank`, `@Positive`, formato ISO 4217) | Las reglas quedan declaradas en el DTO y los errores salen todos juntos en el `400`. |
| `spring-boot-starter-data-jpa` + `postgresql` | Persistencia | Un solo modelo de acceso; Spring Data arma el historial con filtros dinámicos (`Specification`) y paginación. |
| `spring-boot-starter-flyway` + `flyway-database-postgresql` | Esquema versionado (`V1`…`V5`) | La base se crea igual en cualquier entorno; Hibernate solo valida que el esquema coincida (`ddl-auto: validate`). |
| `spring-boot-starter-kafka` | Relay del outbox, consumers, reintentos con backoff y DLT | `DefaultErrorHandler` y `DeadLetterPublishingRecoverer` resuelven reintentos y DLT sin código propio. |
| `spring-boot-starter-data-redis` | Atajo de idempotencia | Lecturas en memoria para los reintentos; con TTL nativo para expirar las keys. |
| `resilience4j-circuitbreaker` | Circuit breaker hacia las redes externas | Librería chica y explícita: se usa en código, sin anotaciones ni AOP. Los reintentos no la necesitan: los resuelve Spring Kafka. |
| `spring-boot-starter-actuator` | `/actuator/health` | El healthcheck de Docker Compose espera a que la API esté lista. |
| `spring-boot-starter-*-test` (JUnit 5, Mockito, AssertJ) | Tests unitarios y `@WebMvcTest` | Vienen con Spring Boot; no se agregó nada más. |
| **WireMock** (solo en Docker) | Simular la red de tarjetas y la bancaria | No es una dependencia de la app: corre como un servicio aparte, así la app hace llamadas HTTP reales con timeouts reales. |

No se usa Lombok ni MapStruct: los DTOs y los value objects son `record` de Java y el mapper está escrito a mano, para que no haya
código generado que explicar.

## Rendimiento del historial (medido)

Medido con `EXPLAIN ANALYZE` sobre el SQL que genera Hibernate, con **200.008 transacciones**: 5.000 usuarios con
~34 transacciones cada uno y un usuario "pesado" con 30.000.

| Consulta | Plan de PostgreSQL | Tiempo |
|---|---|---|
| Usuario normal, página 0 | BitmapOr de los índices `(user_id, created_at)` y `(counterparty_id, created_at)` + top-N | 0,5 ms |
| Usuario pesado (30.000), página 0 | BitmapOr + top-N heapsort | 13 ms |
| Usuario pesado, página 1000 (`OFFSET 20000`) | BitmapOr + orden en disco | 41 ms |
| Usuario pesado + búsqueda de texto | BitmapOr + filtro sobre sus filas | 36 ms |

Los índices se usan siempre: el filtro `user_id = X OR counterparty_id = X` (un P2P aparece al emisor y al
receptor) combina los dos índices y nunca recorre la tabla. Todas las consultas responden en menos de 50 ms con
un usuario 700 veces más grande que el promedio, así que no se agregaron más índices. Si el volumen por usuario
crece: paginación por cursor (keyset), una tabla de participantes con un índice ya ordenado, y `pg_trgm` o un
motor de búsqueda para el texto.

## Límites conocidos y próximos pasos

| Límite | Por qué se aceptó | Próximo paso |
|---|---|---|
| El circuit breaker es por red, no por banco: un banco caído frena las transferencias a todos. | Alcanza para mostrar el patrón con un solo simulador. | Un circuito por `bank_code`. |
| Los reintentos del consumer son bloqueantes: mientras espera, su partición no avanza. | Simple y conserva el orden por transacción. | Topics de reintento no bloqueantes (`@RetryableTopic`). |
| El relay hace polling cada 500 ms. | Sin infraestructura extra. | CDC con Debezium. |
| Las tasas son una tabla fija cargada por migración, sin vencimiento. | Alcanza para mostrar la conversión y la cotización congelada. | Un adaptador de `ExchangeRateProvider` contra un proveedor real, rechazando cotizaciones viejas. |
| El filtro de monto del historial compara montos nominales (100 USD y 100 EUR valen lo mismo). | El filtro opera sobre lo que pidió el cliente, en su moneda. | Guardar un monto equivalente en una moneda de referencia al crear el pago. |
| Las cuentas se cargan por migración; no hay endpoints de cuentas ni depósitos. | El enunciado pide pagos, no gestión de cuentas. | Endpoints que escriban en el mismo libro de movimientos. |
| La DLT no tiene consumidor ni alertas: se revisa a mano en Kafka UI. | Los mensajes que llegan ahí ya tienen su transacción en un estado final. | Alertas sobre la DLT y sobre `COMPENSATION_FAILED`, y una herramienta de reproceso. |
| SSE no recupera los avisos perdidos durante una reconexión (`Last-Event-ID` no se usa). | El estado se recupera con `GET`; la notificación es una comodidad. | Guardar los últimos eventos por usuario y reenviar los posteriores a `Last-Event-ID`. |
| Broadcast: cada instancia lee todos los cambios aunque no tenga al usuario. | Con pocas instancias el costo es despreciable. | Registrar en Redis qué instancia tiene a cada usuario y enrutar. |
| No hay tests de integración automáticos con la infraestructura real. | El flujo completo se prueba con Docker Compose, la colección de Postman y la consola web. | Tests con Testcontainers (PostgreSQL, Kafka, Redis) en CI. |
| La API no tiene autenticación: cualquiera puede leer el historial o el stream de cualquier `user_id`. | Fuera del alcance del enunciado. | OAuth2 / JWT, tomando el usuario del token en lugar de la URL. |

## Cómo se cubre el enunciado

| Pide el enunciado | Cómo se resuelve | Dónde |
|---|---|---|
| Iniciar un pago con tarjeta, transferencia y P2P | `POST /api/v1/transactions` con el JSON de cada ejemplo; responde `202` | [Ejemplos](#ejemplos) |
| Consultar el estado | `GET /api/v1/transactions/{id}` | [Endpoints](#endpoints) |
| Listar con búsqueda, filtrado y ordenación | `GET /api/v1/users/{user_id}/transactions` con `q`, filtros, `sort` y paginación | [Historial](#historial-de-un-usuario) |
| Mecanismo de compensación | Saga orquestada con pasos anotados y compensación en orden inverso (`void`, `refund`) | [Cómo se procesa un pago](#cómo-se-procesa-un-pago) |
| Idempotencia y consistencia | `Idempotency-Key` con clave primaria en PostgreSQL + Redis; outbox en la misma transacción; saga idempotente; ledger con débito condicionado | [Idempotencia](#idempotencia) · [Decisiones](#decisiones-técnicas) |
| Integración con un frontend en tiempo real | SSE por usuario, con broadcast entre instancias; historial y estado por `GET` | [Tiempo real](#tiempo-real-sse) |
| Java 11 o 17 con Spring Boot y librerías justificadas | Java 17, Spring Boot 4.1 | [Librerías](#librerías-y-por-qué) |
| Fácil de extender con nuevos tipos | `PaymentProcessor` por tipo (Strategy); la saga no cambia | [Arquitectura](#arquitectura) |
| Escalabilidad y rendimiento | Instancias sin estado detrás de un balanceador, Kafka con 6 particiones, relay con `SKIP LOCKED`, historial medido con 200.000 filas | [Cómo escala](#cómo-escala) · [Rendimiento](#rendimiento-del-historial-medido) |
| Multimoneda y tasas de cambio | Cuentas por moneda, tasas contra USD, cotización congelada, `BigDecimal` con `HALF_EVEN` | [Cuentas y multimoneda](#cuentas-y-multimoneda) |
| Diagramas y servicios involucrados | Diagrama de componentes, de secuencia y de estados; tabla de servicios | [Arquitectura](#arquitectura) · [Servicios](#servicios) |
| Instrucciones para ejecutar y probar | Docker Compose, colección de Postman, consola web, `curl` de ejemplo y `./mvnw test` | [Levantar todo](#levantar-todo) · [Tests](#tests) |
| Ejemplos de datos | Los tres ejemplos del enunciado, con request y respuesta, y datos que fuerzan cada falla | [Ejemplos](#ejemplos) · [Escenarios](#escenarios-simulados) |
