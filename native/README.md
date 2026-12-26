# La Valiente, app para Android

La app con la que se atiende el mostrador: recibir ropa, entregarla, cobrar, vender insumos,
anotar gastos y cerrar la caja. Está hecha en Kotlin con Jetpack Compose y reemplaza a la
anterior, en Flutter, que quedó en el historial de git (commit `77bc35b`). El porqué está en el
plan 0008 del repositorio del backend (`docs/plans/0008-app-nativa-ux/PLAN.md`).

## Compilar

Hace falta JDK 17 o más nuevo y el SDK de Android (plataforma 36).

```bash
./gradlew :app:assembleDebug        # para programar; se instala como «Valiente Dev»
./gradlew :app:testDebugUnitTest    # precios, vuelto, caja, sincronización, sesión
./gradlew :app:assemblePrueba       # optimizada como la final, pero contra el backend de desarrollo
./gradlew :app:assembleRelease      # la que se reparte
```

| Variante | Se instala como | Backend | Sirve para |
|---|---|---|---|
| `debug` | Valiente Dev (`gt.lavaliente.app.dev`) | `../dev.json` | Programar |
| `prueba` | Valiente Prueba (`gt.lavaliente.app.prueba`) | `../dev.json` | Medir y revisar lo que se va a entregar, también en emulador |
| `release` | La Valiente (`gt.lavaliente.app`) | `../prod.json` | Los teléfonos del negocio |

La `release` solo trae el código para teléfonos, así que en el emulador se cierra al abrir. Para probarla ahí:
`.\gradlew.bat :app:assembleRelease -Pemulador`. Esa no se publica.

Las tres conviven en el mismo teléfono.

Los usuarios y contraseñas para probar contra el backend de desarrollo se anotan en
`usuarios-de-prueba.md`, en esta carpeta y fuera de git.

### A qué backend se conecta

Lo dicen dos archivos en la raíz, `dev.json` y `prod.json`, que no están en el repositorio porque
es público (`dev.json.example` y `prod.json.example` son las plantillas). Para
una sola compilación:

```bash
./gradlew :app:assembleDebug -PapiBaseUrl=http://10.0.2.2:8000
```

Sin `prod.json` la versión final apunta a una dirección que no existe y se nota en el primer
inicio de sesión. La versión final solo habla `https`; la de programar acepta `http` hacia
cualquier computadora de la red.

### La firma

Android solo deja actualizar una app si la versión nueva trae **la misma firma**. La llave ya
existe: `lavaliente.jks` y su contraseña en `keystore.properties`, las dos en esta carpeta y fuera
de git. **Si se pierde, hay que desinstalar la app de cada teléfono para volver a instalarla**, así
que tiene que haber dos copias fuera de la computadora.

En una computadora nueva se copian esos dos archivos desde el respaldo. No se crea otra llave. Sin
ellos, `assembleRelease` firma con la de depuración: sirve para probar, no para repartir.

## Publicar una versión

```powershell
.\publicar.ps1
```

Desde la raíz del repositorio. Pregunta qué cambió y pide un usuario administrador; sube el número
de versión (`version.properties`), compila, firma y manda el archivo al servidor de `prod.json`. A
los teléfonos les sale «Actualizar» al abrir la app. Después se guarda en git el cambio de
`version.properties`.

- **Primero el backend**, si la versión nueva usa algo que el publicado todavía no tiene.
- Si falla a medio camino no se publicó nada: se corre otra vez.
- Un error publicado se corrige publicando otra versión. Android no instala una anterior encima.
- `-Variante prueba` hace el mismo recorrido con «Valiente Prueba» y el servidor de `dev.json`.

**La primera vez en cada teléfono** no hay botón todavía: se abre `https://<servidor>/app` en el
teléfono (se puede mandar por WhatsApp), se baja y se instala. Android pregunta si se confía en el
navegador para instalar; es una sola vez.

El porqué de cada cosa está en el plan 0009 del backend (`docs/plans/0009-actualizar-app/PLAN.md`).

## Cómo pasar de la app anterior a esta

1. **Primero el backend.** Esta app usa operaciones que la versión publicada no conoce (deshacer
   una entrega, quitar un cobro, pagar un gasto atrasado, contraseña nueva). Lleva una migración:
   `alembic upgrade head`.
2. En la app anterior, revisar que no quede nada pendiente de subir.
3. Publicar esta con `publicar.ps1`, abrir el enlace en cada teléfono y entrar con el mismo
   usuario. La primera vez baja todo y necesita internet.
4. Usarla unos días con la anterior todavía instalada. Las dos hablan con el mismo sistema.
5. Quitar la anterior.

## Cómo está organizada

```
app/src/main/java/gt/lavaliente/app/
  core/      dinero, fechas, textos y permisos: funciones puras
  domain/    precios, vuelto, existencias, horas extra, mensajes de WhatsApp: funciones puras
  data/db/   la copia local (Room sobre SQLCipher)
  data/net/  el cliente del backend y la traducción de sus errores
  data/sync/ subir lo hecho aquí y bajar lo de los demás
  data/      lo que las pantallas usan: Tickets, Till, Customers, Staff, Catalog
  ui/theme/  colores, letra y tamaños
  ui/kit/    bloques, botones, hojas, teclado, avisos, etiqueta de boleta, movimiento
  ui/icons/  los dibujos de prendas y servicios
  ui/screens/ las pantallas
```

Reglas que sostienen lo demás:

- **La pantalla nunca espera a la red.** Todo se lee y se escribe en el teléfono. `Store.write`
  guarda en una misma transacción lo que se ve y la operación que hay que subir.
- **Solo lo administrativo pide conexión**: precios, usuarios, existencias, cerrar un día.
- **El dinero son enteros**, en centavos. Nunca `Double`.
- **El día es el de Guatemala** (UTC−6), no el del teléfono. En pantalla sale de `LocalToday`.
- **Lo que se puede deshacer espera** nueve segundos y medio antes de salir. Deshacer es devolver
  las filas y borrar la operación: el servidor no se entera.
- **Los precios se calculan dos veces**, aquí y en el servidor, y tienen que dar lo mismo.
  `PricingTest` repite los casos de `tests/unit/test_order_pricing.py`: si cambia uno, cambia el otro.
- **Agregar un campo que ya manda el servidor** es agregarlo a su entidad en `Entities.kt`, con el
  mismo nombre en camelCase, subir la versión de `AppDb` y declarar su `AutoMigration`. Sin la
  migración la app no abre, a propósito: los teléfonos pueden tener trabajo sin subir.
- **La portada se quita cuando la primera pantalla ya está completa.** `Till.warmUp` lee la caja
  antes y `MainActivity` espera a que Inicio esté armado (`Placed`). Si Inicio llega a necesitar
  otro dato para no moverse al abrir, se agrega ahí.
- **El fucsia es solo para lo que sigue.** Un botón fucsia por pantalla. Verde, ámbar, rojo y azul
  informan; no decoran.
- **Nada se mueve bajo el dedo.** Los avisos flotan (`Notices.kt`) y los botones que guardan ignoran
  el segundo toque (`calmly` en `Kit.kt`).
- **Un botón apagado siempre dice qué falta**, y lo que el servidor rechaza se explica en español
  (`Failures.kt`).

## Letra y dibujos

La letra es [Manrope](https://github.com/sharanda/manrope), con licencia SIL OFL 1.1
(`licencias/Manrope-OFL.txt`). Los iconos de trazo a dos tintas (`f_*` y `g_*` en
`res/drawable`) son propios; los de un solo color (`ic_*`) son Material Symbols, con licencia
Apache 2.0. Los que se pintan con sus propios colores están en la lista de `ui/icons/Figures.kt`.
