# SQL Workbench/J

SQL Workbench/J es una herramienta de consulta SQL para bases de datos, independiente del motor y escrita en Java. Funciona con cualquier base de datos que tenga un controlador JDBC, tanto con interfaz gráfica como en modo consola o por lotes.

Este es el repositorio Git público del proyecto.

- **Descargar esta versión (instalable): https://github.com/JNACHO2001/workbench/releases/latest**
- Reportar un problema de esta versión: https://github.com/JNACHO2001/workbench/issues
- Página del proyecto original: http://www.sql-workbench.eu
- Licencia: https://www.sql-workbench.eu/manual/license.html
- Código bajo licencia Apache 2.0 (ver [`LICENSE`](LICENSE))

## Características principales

- **Editor SQL** con resaltado de sintaxis, autocompletado, formateador de sentencias y macros.
- **Múltiples conexiones y perfiles**, con soporte para túneles SSH.
- **Explorador de objetos de la base de datos**: tablas, vistas, índices, triggers, procedimientos, dependencias y claves foráneas.
- **Edición de datos** directamente sobre los resultados, con navegación por filas padre e hijas.
- **Exportación e importación** de datos en varios formatos (texto/CSV, XML, HTML, JSON, Excel y OpenDocument, SQL `INSERT`, DbUnit), con transformación mediante plantillas XSLT.
- **Copia de datos entre bases** (`WbCopy`) y comparación de datos y esquemas (`WbDataDiff`, `WbSchemaDiff`), incluida la generación de scripts de migración para Liquibase, PostgreSQL, Oracle, SQL Server y Derby.
- **Informes de esquema** (`WbSchemaReport`) y búsqueda de texto en datos y código fuente de objetos (`WbGrepData`, `WbGrepSource`).
- **Asistente de IA** que escribe el SQL por ti a partir de lo que pides (Claude, ChatGPT, Gemini o DeepSeek, con tu propia clave, o sin clave pegando en un chat del navegador). El SQL queda en el editor para que lo revises y nunca se ejecuta solo.
- **Lenguaje de scripting propio** con comandos `Wb*` (variables, ejecución de scripts, condiciones, etc.), útil para automatizar tareas por lotes.
- **Modo consola** para trabajar sin entorno gráfico.
- Apariencia moderna con [FlatLaf](https://www.formdev.com/flatlaf/).
- **Actualización desde el programa**: *Ayuda > Buscar actualizaciones* descarga e instala la versión nueva de las Releases de este repositorio, con tu confirmación.

## Capturas

Ventana principal con el explorador de objetos, el editor SQL y los resultados (con la fila de filtros bajo cada columna):

![Ventana principal](docs/capturas/principal.png)

Diagrama entidad-relación de las tablas de un esquema. Al pasar el cursor sobre una tabla se resaltan sus relaciones y se atenúa el resto:

| Diagrama E-R | Tabla resaltada |
| --- | --- |
| ![Diagrama E-R](docs/capturas/diagrama-er.png) | ![Diagrama E-R con una tabla resaltada](docs/capturas/diagrama-er-resaltado.png) |

*Las capturas usan una base de datos de ejemplo con datos inventados.*

## Asistente de IA para escribir SQL

Escribes lo que necesitas, por ejemplo *"los clientes de Cali que compraron más de 3 veces este año"*, y una IA escribe la consulta en el editor. **El asistente nunca ejecuta nada:** tú lees el SQL, lo corriges si hace falta y lo ejecutas como siempre.

**Servicios:** Claude (Anthropic), ChatGPT (OpenAI), Gemini (Google) y DeepSeek. Necesitas tu propia clave de API de cada servicio que quieras usar; el servicio puede cobrar por el uso. También puedes usar un chat del navegador sin clave (ver más abajo).

**Configurarlo (una sola vez):**

1. *Herramientas > Opciones > Asistente de IA*.
2. Pega la clave del servicio, elige el modelo (o pulsa *Cargar modelos* para ver los que tu clave permite) y pulsa *Probar conexión*.
3. Elige el servicio que quieres usar por defecto.

**Usarlo:**

1. Conéctate a una base de datos y abre el asistente: botón de chispas de la barra de herramientas, menú *SQL > Asistente de IA...*, clic derecho en el editor o `Ctrl+Mayús+I`.
2. Escribe lo que necesitas y pulsa *Generar* (`Ctrl+Enter`). Puedes cambiar de servicio en cada consulta.
3. El SQL aparece en el editor, debajo del cursor, con un comentario que dice qué pediste y qué IA lo escribió. Si tenías SQL seleccionado y la casilla está marcada, ese SQL es el punto de partida (por ejemplo *"agrégale el total por mes"*) y se reemplaza por el nuevo.

**Sin clave de API (chat en el navegador):** si no quieres usar una clave, elige el servicio *Chat en el navegador (sin API)* (en *Opciones > Asistente de IA* puedes escoger el chat que se abre: Claude, ChatGPT, Gemini, DeepSeek u otro). Al pulsar *Generar*, el programa copia el mensaje (la estructura del esquema y tu pedido) al portapapeles y abre el chat. Tú pegas el mensaje en el chat (`Ctrl+V`) y lo envías; cuando la IA responde, copias su respuesta y vuelves al programa: la respuesta se toma sola del portapapeles (o la pegas en la ventana) y pulsas *Usar la respuesta*. El SQL queda en el editor igual que con los demás servicios. El programa no envía nada al chat por sí mismo y no usa tu sesión del navegador: lo que sale del equipo lo decides tú al pegarlo. En esquemas muy grandes (más de 120 tablas) hay dos pasos, y se pega dos veces; con *Elegir tablas...* se evita el primero.

**Cómo trabaja por dentro:** primero lee la estructura del esquema (tablas, columnas con su tipo, llaves primarias y foráneas y vistas); después detecta el motor (PostgreSQL, Informix, Oracle, SQL Server, MySQL, H2...) y su versión para pedir el SQL en el dialecto correcto; y al final envía todo junto con tu pedido. Si el esquema es muy grande (más de 120 tablas y vistas), lo hace en dos pasos: primero le envía a la IA los nombres de todas las tablas con los nombres de sus primeras columnas (nunca datos) y ella dice cuáles hacen falta (sirve aunque los nombres sean abreviaturas, como `mst01` para pacientes), y después envía todas las columnas de esas tablas junto con tu pedido. Con *Elegir tablas...* puedes indicar tú cuáles mirar y se salta el primer paso. La estructura se lee **en segundo plano al conectar** (si ya hay una clave configurada) y se guarda mientras la conexión siga abierta, así el asistente no tiene que esperar (*Releer esquema* la actualiza; se puede desactivar en *Opciones > Asistente de IA*). Para esto usa **una conexión propia**: la conexión donde ejecutas tus consultas nunca se usa ni se bloquea, y si algo tarda demasiado el asistente cierra solo su conexión.

**Privacidad y seguridad:**

- Al servicio solo se le envía la **estructura** (nombres de tablas y columnas, tipos y relaciones), **nunca los datos de las filas**. El botón *Ver qué se va a enviar* muestra el texto exacto antes de enviarlo.
- Con el chat del navegador, lo que sale del equipo es el mensaje que tú pegas en el chat: puedes leerlo y cambiarlo antes de enviarlo. Tu pedido y la estructura quedan sujetos a las condiciones del chat que uses; el programa nunca ve ni guarda tu sesión del navegador.
- La clave **no va en el código ni en el repositorio**. Se guarda solo en la carpeta de configuración de tu equipo, con la misma protección que las contraseñas de los perfiles de conexión (con contraseña maestra queda cifrada; sin ella solo queda ofuscada). No se escribe en el registro.
- Si la sentencia generada modifica datos o la estructura (`UPDATE`, `DELETE`, `DROP`, `ALTER`...), el comentario del editor y un aviso lo dicen claramente.
- Si la IA no puede hacer lo pedido, te explica por qué en la ventana y no toca el editor.

## Requisitos

- **Sistema operativo**: Windows, Linux o macOS.
- **Java 25 o superior** instalado en el equipo. Si no lo tienes, el zip incluye `download_jre.cmd` (Windows) y `download_jre.sh` (Linux / macOS), que descargan uno junto a la aplicación.
- El **controlador JDBC** de la base de datos a la que te quieras conectar (por ejemplo, el de PostgreSQL o el de Informix). No viene incluido: se descarga o se indica desde la propia aplicación (*Archivo > Administrar drivers...*).
- Opcional: las bibliotecas adicionales para funciones concretas (por ejemplo, exportación a Excel o JNA) se copian en la carpeta `ext`.

No hace falta instalar nada más ni tener permisos de administrador: el programa es portátil.

## Cómo instalarlo

1. Descarga `sqlworkbench-X.Y.Z.zip` de la [última versión](https://github.com/JNACHO2001/workbench/releases/latest) (en la sección *Assets*). No descargues *Source code*: es solo el código fuente.
2. **Descomprime todo el zip** en una carpeta, por ejemplo `C:\SQLWorkbench`. No lo abras desde dentro del zip.
3. Ábrelo:
   - **Windows**: doble clic en `sqlworkbench.cmd`.
   - **Linux / macOS**: en una terminal, `chmod +x sqlworkbench.sh` (solo la primera vez) y luego `./sqlworkbench.sh`.
4. Para conectarte a tu base de datos, indica el driver JDBC de ese motor en *Archivo > Administrar drivers...*.

**Actualizar**: el programa avisa cuando hay una versión nueva en las [Releases](https://github.com/JNACHO2001/workbench/releases/latest) de este repositorio, y también puedes buscarla tú en *Ayuda > Buscar actualizaciones* (el menú *Ayuda* solo tiene esa opción y *Acerca de*). Si hay una versión nueva, la ventana muestra el botón **Actualizar ahora**: te pregunta si quieres actualizar, descarga el zip de la versión nueva (con porcentaje de avance; si cierras la ventana, se cancela), comprueba que el archivo está completo y, al aceptar, cierra el programa (te pregunta si hay algo sin guardar), copia los archivos nuevos sobre la carpeta del programa y lo abre otra vez con la versión nueva. No se toca nada hasta que el programa se cierra; si algún archivo no se puede reemplazar, se devuelve todo como estaba y se abre la versión anterior (el detalle queda en un archivo `update.log` dentro de la carpeta temporal `sqlworkbench-update-...`). Tus conexiones y tu configuración se guardan fuera de la carpeta del programa, así que se conservan. Las versiones 1.2.2 y anteriores no tienen el botón *Actualizar ahora*: para pasar a la 1.3.0 descarga el zip y descomprímelo en otra carpeta; de ahí en adelante puedes actualizar desde el programa. Si el programa no puede reemplazarse solo (por ejemplo, la carpeta no permite escribir), el botón dice **Descargar la versión nueva** y abre la página de descarga: descomprime el zip en otra carpeta.

**Desinstalar**: borra la carpeta del programa.

**Si no abre**: comprueba que descomprimiste todo el zip y que tienes Java 25 o superior (`java -version`). En Windows, abre la carpeta, escribe `cmd` en la barra de direcciones, pulsa Enter y ejecuta `sqlworkbench.cmd` desde esa ventana para ver el mensaje de error. Hasta la versión 1.2.0, el programa no abría si la carpeta tenía paréntesis en el nombre (por ejemplo `sqlworkbench (1)`); está corregido desde la 1.2.1.

## Novedades de la versión 1.3.0

- **Asistente de IA para escribir SQL** (Claude, ChatGPT, Gemini y DeepSeek, con tu propia clave): lee la estructura de tu base, detecta el motor y deja la consulta en el editor para que la revises. Nunca se ejecuta sola y solo envía la estructura, nunca los datos. Ver [Asistente de IA para escribir SQL](#asistente-de-ia-para-escribir-sql).
  - Se abre con el botón de la barra, *SQL > Asistente de IA...* o `Ctrl+Mayús+I`.
  - En bases con muchas tablas, primero la IA elige las tablas que necesita y después se leen solo esas.
  - La estructura se lee en segundo plano al conectar, con una conexión aparte: tus consultas y tu conexión no se bloquean.
  - Si la consulta modifica datos (`UPDATE`, `DELETE`, `DROP`...), avisa antes. Si seleccionas una consulta, el asistente la reemplaza completa.
- ***Ayuda > Buscar actualizaciones* instala la versión nueva**: pregunta, descarga, cierra el programa, copia los archivos y lo abre otra vez, conservando tus conexiones y tu configuración. Si algo falla, vuelve a la versión anterior. El menú *Ayuda* quedó solo con *Buscar actualizaciones* y *Acerca de*.
- Icono nuevo en *Exportar a Excel*.

## Novedades de la versión 1.2.2

- El diseño nuevo (FlatLaf con esquinas redondeadas, barras finas y filas alternas) ya se activa en el zip publicado. En la 1.2.0 y la 1.2.1 el programa no encontraba FlatLaf en la carpeta `lib/` y arrancaba con el aspecto anterior.
- El aviso de versiones nuevas consulta las Releases de este repositorio, no la página del proyecto original.
- *Ayuda > Reportar un problema* y *Acerca de* llevan a este repositorio de GitHub.
- *Acerca de* y el registro muestran el número de versión (por ejemplo "Versión 1.2.2").

## Ejecución

Una vez descomprimido, los scripts de arranque incluidos (también están en [`scripts/`](scripts)) son:

| Plataforma | Interfaz gráfica | Modo consola |
|---|---|---|
| Linux / macOS | `sqlworkbench.sh` | `sqlwbconsole.sh` |
| Windows | `sqlworkbench.cmd` | `sqlwbconsole.cmd` |

La clase principal es `workbench.WbStarter`. Los scripts buscan Java en este orden: carpeta `jre` junto a la aplicación, variable `WORKBENCH_JDK`, `JAVA_HOME` y, por último, el `java` del `PATH`. Con la variable `WB_JAVA_OPTIONS` puedes pasar opciones adicionales a la JVM.

También hay scripts `download_jre.*` para descargar un JRE junto a la aplicación.

## Compilación

El proyecto puede compilarse con **Maven** (`pom.xml`) o con **Ant** (`scripts/build.xml`).

```bash
# Con Maven (Java 25 o superior). "clean" evita que queden clases viejas en el jar.
mvn clean package
```

El `pom.xml` genera `sqlworkbench.jar` con `workbench.WbStarter` como clase principal. Las dependencias se esperan en la carpeta `lib/` junto al JAR.

El archivo `scripts/build.xml` contiene los objetivos usados para publicar versiones (`jar`, `release`, `dev-release`, `website`, `generate-lexer`, entre otros).

> Nota: el código fuente usa la codificación `ISO-8859-15`.

## Pruebas

Las pruebas unitarias se ejecutan con JUnit. Por defecto (perfil `test-default`) se excluyen las pruebas del grupo `DBTest`, que necesitan un servidor de base de datos real, y se usan H2 y HSQLDB como dependencias de prueba. El `pom.xml` incluye además perfiles de Maven para probar contra motores reales:

`test-postgres`, `test-oracle`, `test-mssql`, `test-mysql`, `test-mariadb`, `test-firebird` y `test-db2`.

En [`scripts/`](scripts) hay scripts SQL de ayuda para preparar esos entornos (`create_postgres_test_db.sql`, `create_oracle_test_user.sql`, `firebird_grants.sql`).

```bash
mvn test                      # pruebas por defecto
mvn test -Ptest-postgres      # ejemplo: pruebas contra PostgreSQL
```

## Estructura del repositorio

```
.
├── pom.xml                  Configuración de Maven
├── src/
│   ├── main/
│   │   ├── java/            Código fuente (paquete workbench, jline, org)
│   │   └── resources/       Textos de la interfaz, ayuda de comandos y plantillas SQL por motor
│   └── test/                Pruebas unitarias y recursos de prueba
├── scripts/                 Scripts de arranque, build.xml (Ant), historial de versiones y scripts SQL de prueba
├── xslt/                    Plantillas XSLT para exportar datos y generar informes y scripts de diferencias
├── website/                 Contenido del sitio web y capturas de pantalla
├── nb-license-header.txt    Cabecera de licencia para los archivos fuente
└── LICENSE                  Apache License 2.0
```

Dentro de `src/main/java/workbench` los paquetes principales son:

| Paquete | Contenido |
|---|---|
| `gui` | Interfaz gráfica: editor, perfiles, explorador de objetos, acciones, componentes |
| `sql` | Análisis y ejecución de SQL, formateador, macros y comandos `Wb*` (`sql/wbcommands`) |
| `db` | Acceso a metadatos y soporte específico para cada motor de base de datos |
| `storage` | Manejo de conjuntos de resultados y datos |
| `console` | Modo consola |
| `ai` | Asistente de IA: lectura del esquema, ficha del motor, conexión con los servicios y claves |
| `ssh` | Túneles SSH |
| `liquibase` | Integración con Liquibase |
| `resource`, `util`, `log` | Configuración, recursos, utilidades y registro |

## Dependencias principales

JSch (SSH), FlatLaf (apariencia), Apache POI y SODS (Excel y OpenDocument), Apache Log4j 2, DbUnit y JNA.

Las versiones exactas están en [`pom.xml`](pom.xml).

Los iconos de la interfaz son de [Lucide](https://lucide.dev) (licencia ISC, ver [`LUCIDE-LICENSE.txt`](src/main/resources/workbench/resource/images/LUCIDE-LICENSE.txt)).

## Idiomas

Los textos de la interfaz y la ayuda de los comandos están disponibles en inglés y alemán (`src/main/resources/language`).

## Valores del mantenedor

El mantenedor de este proyecto defiende los siguientes valores:

- derechos humanos
- diversidad
- inclusión
- justicia social
- igualdad
- protección del clima

El mantenedor de este proyecto rechaza lo siguiente:

- racismo
- fascismo
- desigualdad
