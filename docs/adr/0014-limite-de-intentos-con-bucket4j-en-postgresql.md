# ADR 0014: Límite de intentos con Bucket4j en PostgreSQL

**Estado:** aprobado e implementado (2026-12-14). Reemplaza el límite en memoria del ADR 0002.

## Contexto

`AttemptLimiter` contaba los intentos de login, registro y recuperación en un `ConcurrentHashMap` con ventana fija (ADR 0002). Tenía dos limitaciones conocidas:
- **Se reiniciaba con el backend:** un atacante solo necesitaba esperar un despliegue o un reinicio.
- **No se compartía entre instancias:** con dos backends, cada uno contaba por su lado y el límite real se duplicaba.

## Decisión

**Bucket4j (8.23.0) con el estado en una tabla de PostgreSQL** (`rate_limit_buckets`, migración V15), mediante `PostgreSQLSelectForUpdateBasedProxyManager`.

- **Algoritmo token bucket:** cada acción es un balde con fichas que se recargan de a poco (`refillGreedy`).

  | Acción | Fichas | Recarga completa | Ritmo de recarga |
  |---|---|---|---|
  | Login (por email + IP) | 5 | 15 min | 1 cada 3 min |
  | Registro (por IP) | 5 | 1 h | 1 cada 12 min |
  | Recuperación (por email + IP) | 3 | 15 min | 1 cada 5 min |

- **Cada intento gasta una ficha.** En el login, uno correcto devuelve todas (`removeProxy`). Sin fichas → `TooManyAttemptsException` → 429.
- **La clave se guarda como hash:** `login:` + SHA-256 de `email|ip`. La tabla no guarda emails ni IPs.
- **Concurrencia:** Bucket4j lee el balde con `SELECT … FOR UPDATE`, así dos intentos simultáneos sobre la misma clave se ordenan y no gastan la misma ficha.
- **Fuera de la transacción de quien llama:** Bucket4j toma su propia conexión del pool y confirma cada intento. Un login fallido lanza una excepción que revierte su transacción, pero el intento queda contado. Lo cubre un test.
- **Limpieza:** con `expirationAfterWrite`, cada fila guarda cuándo su balde vuelve a estar lleno. Una tarea cada hora borra las vencidas en lotes de 1.000.
- **Reloj:** Bucket4j usa el `Clock` de la aplicación para recargar las fichas, así los tests lo adelantan sin esperar.

## Alternativas consideradas

| Alternativa | Por qué no |
|---|---|
| Tabla propia con ventana fija y un `INSERT … ON CONFLICT` | Sin dependencias, pero el algoritmo y la concurrencia quedaban a cargo del proyecto. Bucket4j es una librería estándar del ecosistema |
| Bucket4j con Redis | Más rápido, pero suma un servicio a desplegar y respaldar; el volumen de logins no lo necesita |
| `PostgreSQLadvisoryLockBasedProxyManager` | Usa *advisory locks*; `SELECT … FOR UPDATE` es más fácil de entender y suficiente |
| Ventana fija (como antes) | Permite ráfagas en el borde: 5 intentos al final de una ventana y 5 al principio de la siguiente |

## Consecuencias

- **El bloqueo sobrevive a un reinicio** y lo comparten todas las instancias (verificado: tras 5 fallos y un reinicio, el login sigue en 429).
- **Recuperación gradual:** después de un bloqueo de login vuelve un intento cada 3 minutos, no los 5 de golpe.
- **Cada intento hace 2 o 3 consultas** y ocupa una segunda conexión del pool mientras dura. Es aceptable para endpoints de autenticación.
- **Una dependencia nueva** (`bucket4j_jdk17-postgresql`, que trae `bucket4j_jdk17-core`).
- **El vencimiento usa la hora real del sistema**, no el `Clock` de la aplicación (así lo implementa Bucket4j). El test de limpieza simula el vencimiento con un `UPDATE`.
- **La tarea de limpieza corre en cada instancia,** como las demás; es inofensivo porque borra con `FOR UPDATE SKIP LOCKED`.
