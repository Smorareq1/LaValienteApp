# La Valiente

App de Android para atender la lavandería **La Valiente**, Cobán: recibir ropa, entregarla, cobrar,
vender insumos, anotar gastos y cerrar la caja. Funciona sin señal y sincroniza sola.

Está hecha en Kotlin con Jetpack Compose y vive en [`native/`](native/README.md). Ahí se explica
cómo compilarla, firmarla, repartirla y cómo está organizada.

```bash
cp dev.json.example dev.json      # la dirección del backend de desarrollo
cp prod.json.example prod.json    # la del backend de producción
cd native
./gradlew :app:installDebug       # para programar
./gradlew :app:assembleRelease    # la que se reparte
```

`dev.json` y `prod.json` no se versionan: este repositorio es público.

La app anterior, en Flutter, se retiró en diciembre de 2026. Su última versión es el commit
`77bc35b`.
