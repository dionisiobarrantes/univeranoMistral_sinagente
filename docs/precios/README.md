# Lista de precios

## Archivos y estado

- `lista_de_precios_original_multilingue.csv`: copia de seguridad del documento original, con 336 filas en cuatro idiomas.
- `lista_de_precios_castellano_simple.csv`: copia del documento monolingüe anterior. Contiene las 84 filas en castellano del original, sin la columna `idioma` y sin otros cambios.
- `lista_de_precios_normalizado.csv`: versión activa en la library como `lista_de_precios.csv`, con ID `48138e99-1170-4a31-a43e-1025a4740d3c`. Contiene las mismas 84 filas, ordenadas y con grupo de edad, estancia, alojamiento y vigencia explícitos.

## Normalización

La versión activa conserva `id_precio`, `precio` y `descripcion_original` para contrastar cada fila con el original. Sus columnas son:

- `grupo_edad`: `0-5 años`, `5-12 años` o `Adultos`. Las filas que indican expresamente el rango 0-5 se clasifican como `0-5 años`; el resto de filas infantiles, como `5-12 años`. Las filas sin referencia infantil se clasifican como `Adultos`, de acuerdo con el alcance del documento original.
- `estancia`: `Día suelto`, `Fin de semana`, `Estancia completa` o `Días sin pernocta`.
- `alojamiento`: `Litera` o `Tienda`.
- `tarifa`: `Normal`, `Estudiante / Parado/a` o `Apoyo`.
- `vigencia`: `Antes del 1 de julio` o `Después del 1 de julio`.

Un campo vacío significa que el original no especifica esa estancia o alojamiento. Las filas se ordenan por vigencia, grupo de edad, estancia, alojamiento y tarifa.

## Validación de datos

- Las 84 filas conservan el ID, la descripción, la tarifa, el precio y la vigencia de su fila original.
- Hay 28 filas por tarifa y 42 por vigencia; los IDs son únicos y todos los precios son numéricos.
- Las 24 combinaciones de fin de semana están presentes: dos vigencias, dos grupos con tarifa de fin de semana, dos alojamientos y tres tarifas.
- El contenido procesado por la library se comparó con el CSV local: las 84 filas son idénticas.

## Evaluación con LLM

La pregunta usada fue «¿Cuáles son los precios para ir solo el fin de semana?».

| Configuración | Resultado observado |
|---|---|
| `small` + CSV monolingüe simple | Tres respuestas consistentes con los precios infantiles y las vigencias, pero las tres omitieron adultos. |
| `small` + CSV normalizado | Las filas citadas fueron correctas, pero se omitieron grupos o vigencias. Los prompts de aclaración tampoco fueron fiables: no evitó precios parciales iniciales y un seguimiento devolvió 11 € en lugar de 9 €; esos prompts se retiraron. |
| `large` + CSV normalizado | Las tres respuestas iniciales dieron tarifas de adultos correctas en ambas vigencias, pero omitieron las infantiles. Dos seguimientos fueron exactos; otro incluyó el precio correcto y opciones no pedidas. |
| `large` + CSV normalizado + aclaración proactiva | En dos diálogos, las preguntas ambiguas solicitaron edad, alojamiento y vigencia sin mostrar precios. Los seguimientos devolvieron 102 € y 9 € exactos. El tercer escenario no se ejecutó para no exceder el límite de llamadas. |
| `large` + tono revisado | Adulto/tienda/antes: una oración natural con las tarifas de 75 €, 36 € y 101 €, sin campos repetidos ni cierre redundante, en 9,6 s con la redacción final. Adulto/litera/normal/después: 102 € en 6,4 s con la versión anterior del prompt. |

Sin proactividad, las preguntas iniciales con `large` tardaron entre 13,7 y 24,9 s y los seguimientos entre 3,5 y 13,6 s. Con aclaración proactiva, las dos preguntas iniciales tardaron 8,3–9,1 s y los seguimientos 5,1–7,4 s. El enrutado reserva `large` para tarifas y mantiene `small` para el chat general. La proactividad mejoró la pertinencia en los dos diálogos validados, pero la muestra es limitada y **no garantiza todas las preguntas**.

## Verificación local

```bash
mvn clean test-compile
java -cp target/classes:target/test-classes com.example.chatbot.mistral.DirectRagClientTest
mvn package
```

La prueba con mock supera 17 comprobaciones del clasificador, la selección de modelo, la reutilización de los historiales general y de precios y el aislamiento de los prompts proactivo y de tono. `mvn package` genera correctamente el WAR.
