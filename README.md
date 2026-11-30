# BLValidator

Proyecto en etapa inicial para validar Master Bills of Lading. El backend es una base Spring Boot con PostgreSQL y Flyway; el motor de comparación y sus estados tienen una implementación inicial que identifica las secciones Consignee y Description of goods; el procesamiento completo de BL y la interfaz aún no están implementados. Las empresas, plantillas y navieras pueden persistirse desde el código; un servicio interno selecciona la plantilla por el prefijo del BL y la compara con valores ya leídos. Existe un contrato inicial para lectura de PDF, pero aún no hay proveedor conectado ni lectura real o endpoints.

## Ejecutar en desarrollo

Requisitos: Java 21, Maven, Docker y Docker Compose. Definir credenciales locales y levantar PostgreSQL:

```bash
export DB_USERNAME=blvalidator
export DB_PASSWORD=una-clave-local
export DB_URL=jdbc:postgresql://localhost:5432/blvalidator
docker compose up -d
cd backend
mvn spring-boot:run
```

La clave de ejemplo es solo para desarrollo local. El volumen de PostgreSQL conserva los datos entre reinicios. Flyway está configurado y las futuras migraciones se guardarán en `backend/src/main/resources/db/migration/`; las migraciones crean las tablas de empresas, plantillas, navieras y un historial de BL y resultados. El procesamiento interno de valores ya leídos guarda el BL, el intento y sus resultados, incluida la causa cuando no encuentra la naviera o no hay campos evaluables. Un servicio interno permite consultar el historial por empresa. La lectura real de PDF y la eliminación automática del historial aún no están implementadas. Hibernate valida el esquema y no lo modifica automáticamente.

Para compilar y ejecutar las pruebas disponibles: `cd backend && mvn test`. Las pruebas con H2 en memoria comprueban la migración, la restricción de nombre y la persistencia de empresas y la comparación y evaluación de campos; no reemplazan la verificación en PostgreSQL. No hay todavía endpoints de negocio. El arranque requiere una base PostgreSQL accesible.

## Abrir el backend en IntelliJ IDEA

El proyecto Maven está en `backend/pom.xml`, no en la carpeta raíz. Si abriste la raíz y IntelliJ no reconoce las clases ni muestra las opciones de ejecución, abre `backend/pom.xml` desde el panel Project y selecciona **Add as Maven Project** (o **Load Maven Project**). Espera a que termine la importación. También puedes abrir directamente la carpeta `backend` como proyecto.

En **File → Project Structure → Project**, selecciona un JDK 21. Si no aparece, agrégalo desde su directorio de instalación. Para ejecutar una prueba, abre una clase de `backend/src/test/java` y usa el icono verde junto a la clase o al método. La aplicación se inicia desde `BlValidatorApplication`, pero necesita PostgreSQL y las variables `DB_URL`, `DB_USERNAME` y `DB_PASSWORD` configuradas en la ejecución.

En un mapa de teclas estándar, pulsar **Shift dos veces** abre Search Everywhere; para ejecutar la acción que corresponda al contexto se usa el icono verde o el menú contextual. Los atajos pueden cambiar según el mapa de teclas configurado.
