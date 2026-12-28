# EndScript-Compiler

## ¿Qué es EndScript?

**EndScript** es un lenguaje de programación propio, diseñado como variante de un lenguaje base proporcionado por el maestro de la materia. Conserva la estructura y las convenciones del lenguaje de referencia (bloques delimitados por `INICIO` y `FIN`, declaración de variables, estructuras de control, entrada/salida y operadores), pero con sus propias palabras reservadas y símbolos, lo que lo convierte en un lenguaje independiente sobre el cual se construye el compilador.

## Propósito de la materia

El objetivo de la materia es comprender y aplicar **todas las etapas de un compilador** de forma práctica, desarrollando paso a paso un compilador funcional para EndScript. Cada etapa transforma el programa fuente hasta obtener una representación que finalmente pueda **ejecutarse en lenguaje máquina**.

## Etapas del compilador

El proyecto está organizado siguiendo el flujo clásico de compilación:

1. **Análisis léxico (Scanner)** — `ScannerL.java`, `Token.java`
   - Recorre el código fuente y lo divide en tokens (palabras reservadas, identificadores, números, operadores y signos de puntuación).
   - Reporta errores léxicos cuando encuentra caracteres no válidos.

2. **Análisis sintáctico (Parser)** — `Parser.java`, `Nodo.java`
   - Verifica que la secuencia de tokens cumpla la gramática del lenguaje.
   - Construye el árbol de sintaxis del programa y reporta errores sintácticos.

3. **Análisis semántico** — `AnalizadorSemantico.java`, `TablaSimbolos.java`, `Simbolo.java`
   - Valida tipos, declaraciones de variables y consistencia de las expresiones y sentencias.
   - Construye la tabla de símbolos con el nombre, tipo y dirección de memoria de cada variable.

4. **Generación de código intermedio (CI)** — `GeneradorIntermedio.java`
   - Traduce el árbol de sintaxis a un código intermedio en ensamblador (directivas `.MODEL`, `.DATA`, `.CODE`, etiquetas y saltos), usando la tabla de símbolos.

5. **Generación de código objeto (CO)** — `GeneracionObjeto.java`
   - Convierte las instrucciones a código objeto (representación binaria/hexadecimal) con direcciones de memoria, desplazamientos de saltos y la llamada de terminación (`MOV AH, 4CH` / `INT 21H`).

El fin último del proceso es que el código generado pueda llegar a ejecutarse en lenguaje máquina, completando el ciclo fuente → tokens → árbol → validación semántica → código intermedio → código objeto.

## Interfaz

La aplicación cuenta con una interfaz gráfica (`Main.java`, Swing) que permite cargar un programa (desde `pruebas.csv`) y ejecutar cada etapa mediante botones:

- **Scanner**: muestra la lista de tokens reconocidos.
- **Parser**: valida la sintaxis e imprime el árbol.
- **Semántico**: muestra la tabla de símbolos y el resultado del análisis.
- **CI**: genera el código intermedio y permite copiarlo al portapapeles.
- **CO**: genera el código objeto.

## Estructura del proyecto

| Archivo | Responsabilidad |
|---|---|
| `Main.java` | Interfaz gráfica y control de las etapas |
| `ScannerL.java` | Analizador léxico |
| `Token.java` | Definición de tokens y categorías |
| `Parser.java` | Analizador sintáctico |
| `Nodo.java` | Nodo del árbol de sintaxis |
| `AnalizadorSemantico.java` | Análisis semántico |
| `TablaSimbolos.java` / `Simbolo.java` | Tabla de símbolos |
| `GeneradorIntermedio.java` | Generación de código intermedio |
| `GeneracionObjeto.java` | Generación de código objeto |
| `pruebas.csv` | Programa de ejemplo cargado por la interfaz |
