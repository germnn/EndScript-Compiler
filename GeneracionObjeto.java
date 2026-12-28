import java.util.HashMap;
import java.util.Map;

public class GeneracionObjeto {
    private TablaSimbolos tabla;
    private Nodo arbol;
    private StringBuilder sb;
    private int dirCodigo;
    private int contadorEtiquetas;
    
    private Map<String, Integer> direccionesEtiquetas;
    private Map<Integer, String> saltosPendientes;

    public GeneracionObjeto(TablaSimbolos tabla, Nodo arbol) {
        this.tabla = tabla;
        this.arbol = arbol;
        this.sb = new StringBuilder();
        this.dirCodigo = 0;
        this.contadorEtiquetas = 1;
        this.direccionesEtiquetas = new HashMap<>();
        this.saltosPendientes = new HashMap<>();
    }

    public String generarCodigoObjeto() {
    	//sb.append(String.format("%-22s %-64s %s\n", "DIR", "CONTENIDO", "HEX"));

        if (tabla.getTabla().isEmpty()) {
            sb.append(String.format("%-22s %-65s %s\n", toBin16(0), "---", "(Sin variables)"));
        } else {
            for (Simbolo s : tabla.getTabla().values()) {
                String dirBin = toBin16(s.getDireccion());
                if (s.getTipo().equalsIgnoreCase("int")) {
                    // DW = 2 bytes en 00 por defecto (?)
                    sb.append(String.format("%-22s %-64s %s\n", dirBin, "0000 0000 0000 0000", "00 00"));
                } else {
                    // DB = 1 byte en 00 por defecto (?)
                    sb.append(String.format("%-22s %-64s %s\n", dirBin, "0000 0000", "00"));
                }
            }
        }
        sb.append("\n");
        traducirEstructura(arbol);
        
        emitirInstruccion("MOV AH, 4CH (.EXIT)", new int[]{0xB4, 0x4C});
        emitirInstruccion("INT 21H", new int[]{0xCD, 0x21});

        // Resolución de desplazamientos de saltos (Backpatching)
        String resultadoFinal = sb.toString();
        for (Map.Entry<Integer, String> salto : saltosPendientes.entrySet()) {
            int dirSiguienteInstruccion = salto.getKey();
            String nombreEtiqueta = salto.getValue();
            int dirDestino = direccionesEtiquetas.getOrDefault(nombreEtiqueta, dirSiguienteInstruccion);
            
            // Desplazamiento de 8 bits (Complemento a 2 si es salto hacia atrás)
            int offset = (dirDestino - dirSiguienteInstruccion) & 0xFF;
            
            String placeholderBin = "{BIN_" + dirSiguienteInstruccion + "}";
            String placeholderHex = "{HEX_" + dirSiguienteInstruccion + "}";
            
            resultadoFinal = resultadoFinal.replace(placeholderBin, toBin8(offset));
            resultadoFinal = resultadoFinal.replace(placeholderHex, String.format("%02X", offset));
        }

        return resultadoFinal;
    }

    private void traducirEstructura(Nodo nodo) {
        if (nodo == null) return;

        if (nodo.etiqueta.equals("S") && !nodo.hijos.isEmpty()) {
            String tipoSentencia = nodo.hijos.get(0).etiqueta;

            if (tipoSentencia.contains("=") || (nodo.hijos.size() >= 2 && nodo.hijos.get(1).etiqueta.contains("="))) {
                traducirAsignacion(nodo); return;
            }
            if (tipoSentencia.contains("println")) { traducirPrintln(nodo); return; }
            if (tipoSentencia.contains("input")) { traducirInput(nodo); return; }
            if (tipoSentencia.contains("if")) { traducirIf(nodo); return; }
            if (tipoSentencia.contains("while")) { traducirWhile(nodo); return; }
        }

        for (Nodo hijo : nodo.hijos) {
            traducirEstructura(hijo);
        }
    }

    private void traducirAsignacion(Nodo nodoS) {
        Nodo idNodo = nodoS.hijos.get(0);
        Nodo expNodo = nodoS.hijos.get(2);
        String idDestino = extraerValor(idNodo.etiqueta);
        Simbolo simDest = tabla.getTabla().get(idDestino);
        int dirMem = simDest.getDireccion();
        boolean esBoolDest = simDest.getTipo().equalsIgnoreCase("boolean");

        if (expNodo.hijos.size() == 1) {
            String val = obtenerValorExpresion(expNodo);
            if (val.equalsIgnoreCase("true")) val = "1";
            if (val.equalsIgnoreCase("false")) val = "0";

            if (esNumero(val)) {
                int num = Integer.parseInt(val);
                if (esBoolDest) {
                    // MOV [dir], imm8 -> Opcode C6 06 dispLo dispHi imm8
                    emitirInstruccion("MOV " + idDestino + ", " + num,
                            new int[]{0xC6, 0x06, dirMem & 0xFF, (dirMem >> 8) & 0xFF, num & 0xFF});
                } else {
                    // MOV [dir], imm16 -> Opcode C7 06 dispLo dispHi immLo immHi
                    emitirInstruccion("MOV " + idDestino + ", " + num,
                            new int[]{0xC7, 0x06, dirMem & 0xFF, (dirMem >> 8) & 0xFF, num & 0xFF, (num >> 8) & 0xFF});
                }
            } else {
                // Asignación de variable a variable
                cargarEnAX(val);
                guardarDesdeAX(idDestino, dirMem, esBoolDest);
            }
        } else if (expNodo.hijos.size() >= 5) {
            // Operación binaria: ( E OP E )
            Nodo expr1 = expNodo.hijos.get(1);
            Nodo opNodo = expNodo.hijos.get(2);
            Nodo expr2 = expNodo.hijos.get(3);

            String val1 = obtenerValorExpresion(expr1);
            String operador = obtenerSimboloOperador(opNodo).replace("'", "").trim();
            String val2 = obtenerValorExpresion(expr2);

            cargarEnAX(val1);
            cargarEnBX(val2);

            switch (operador) {
                case "@": // ADD AX, BX -> 01 D8 (Siguiendo regla: d=0, reg=BX(011), r/m=AX(000) -> 11 011 000 = D8)
                    emitirInstruccion("ADD AX, BX", new int[]{0x01, 0xD8});
                    break;
                case "#": // SUB AX, BX -> 29 D8 (d=0, reg=BX(011), r/m=AX(000) -> 11 011 000 = D8)
                    emitirInstruccion("SUB AX, BX", new int[]{0x29, 0xD8});
                    break;
                case "&": // MUL BX -> F7 E3 (ModR/M: 11 100 011 = E3)
                    emitirInstruccion("MUL BX", new int[]{0xF7, 0xE3});
                    break;
                case "|": // DIV BX -> F7 F3 (ModR/M: 11 110 011 = F3)
                    emitirInstruccion("DIV BX", new int[]{0xF7, 0xF3});
                    break;
                case "==":
                    // CMP AX, BX -> 39 D8 (d=0, reg=BX(011), r/m=AX(000) -> 11 011 000 = D8)
                    emitirInstruccion("CMP AX, BX", new int[]{0x39, 0xD8});
                    // JE +04 -> 74 04 (salta los 2 bytes de MOV AL,0 y los 2 bytes de JMP +02)
                    emitirInstruccion("JE VERDADERO", new int[]{0x74, 0x04});
                    // MOV AL, 0 -> B0 00
                    emitirInstruccion("MOV AL, 0", new int[]{0xB0, 0x00});
                    // JMP +02 -> EB 02 (salta los 2 bytes de MOV AL,1)
                    emitirInstruccion("JMP FIN_CMP", new int[]{0xEB, 0x02});
                    // MOV AL, 1 -> B0 01
                    emitirInstruccion("MOV AL, 1", new int[]{0xB0, 0x01});
                    break;
            }

            guardarDesdeAX(idDestino, dirMem, esBoolDest);
        }
    }

    private void traducirPrintln(Nodo nodoS) {
        Nodo idNodo = nodoS.hijos.get(1);
        String variable = extraerValor(idNodo.etiqueta);
        
        // 1. Carga previa del argumento (MOV AX, variable)
        cargarEnAX(variable);

        // Etiquetas locales únicas para esta expansión de la macro
        String etqDivPrint = generarEtiqueta("DIV_PRINT");
        String etqOutPrint = generarEtiqueta("OUT_PRINT");

        // 2. SAVE_REGS <AX, BX, CX, DX>
        emitirInstruccion("PUSH AX (SAVE_REGS)", new int[]{0x50});
        emitirInstruccion("PUSH BX (SAVE_REGS)", new int[]{0x53});
        emitirInstruccion("PUSH CX (SAVE_REGS)", new int[]{0x51});
        emitirInstruccion("PUSH DX (SAVE_REGS)", new int[]{0x52});

        // 3. Inicialización de registros (MOV AX, NUM se omite o es MOV AX, AX -> 89 C0)
        emitirInstruccion("MOV AX, AX", new int[]{0x89, 0xC0});
        emitirInstruccion("XOR CX, CX", new int[]{0x31, 0xC9});
        emitirInstruccion("MOV BX, 10", new int[]{0xBB, 0x0A, 0x00});

        // 4. Ciclo DIV_PRINT:
        registrarEtiqueta(etqDivPrint);
        emitirInstruccion("XOR DX, DX", new int[]{0x31, 0xD2});
        emitirInstruccion("DIV BX", new int[]{0xF7, 0xF3});
        emitirInstruccion("PUSH DX", new int[]{0x52});
        emitirInstruccion("INC CX", new int[]{0x41});
        emitirInstruccion("CMP AX, 0", new int[]{0x3D, 0x00, 0x00});
        emitirSalto("JNE " + etqDivPrint, 0x75, etqDivPrint); // 75 = JNE rel8

        // 5. Ciclo OUT_PRINT:
        registrarEtiqueta(etqOutPrint);
        emitirInstruccion("POP DX", new int[]{0x5A});
        emitirInstruccion("ADD DL, 30H", new int[]{0x80, 0xC2, 0x30});
        emitirInstruccion("MOV AH, 02H", new int[]{0xB4, 0x02});
        emitirInstruccion("INT 21H", new int[]{0xCD, 0x21});
        emitirSalto("LOOP " + etqOutPrint, 0xE2, etqOutPrint); // E2 = LOOP rel8

        // 6. NEW_LINE (Imprime Retorno de Carro 0DH y Salto de Línea 0AH)
        emitirInstruccion("MOV AH, 02H (NEW_LINE)", new int[]{0xB4, 0x02});
        emitirInstruccion("MOV DL, 0DH (CR)", new int[]{0xB2, 0x0D});
        emitirInstruccion("INT 21H", new int[]{0xCD, 0x21});
        emitirInstruccion("MOV DL, 0AH (LF)", new int[]{0xB2, 0x0A});
        emitirInstruccion("INT 21H", new int[]{0xCD, 0x21});

        // 7. RESTORE_REGS <DX, CX, BX, AX>
        emitirInstruccion("POP DX (RESTORE_REGS)", new int[]{0x5A});
        emitirInstruccion("POP CX (RESTORE_REGS)", new int[]{0x59});
        emitirInstruccion("POP BX (RESTORE_REGS)", new int[]{0x5B});
        emitirInstruccion("POP AX (RESTORE_REGS)", new int[]{0x58});
    }
    
    private void traducirInput(Nodo nodoS) {
        Nodo idNodo = nodoS.hijos.get(1);
        String variable = extraerValor(idNodo.etiqueta);
        Simbolo sim = tabla.getTabla().get(variable);
        int dirMem = sim.getDireccion();

        // MOV AH, 1 -> B4 01
        emitirInstruccion("MOV AH, 1", new int[]{0xB4, 0x01});
        // INT 21H -> CD 21
        emitirInstruccion("INT 21H", new int[]{0xCD, 0x21});
        // MOV [dir], AL -> A2 dispLo dispHi
        emitirInstruccion("MOV " + variable + ", AL", new int[]{0xA2, dirMem & 0xFF, (dirMem >> 8) & 0xFF});
    }

    private void traducirIf(Nodo nodoS) {
        Nodo expNodo = nodoS.hijos.get(1);
        Nodo bloqueThen = nodoS.hijos.get(3);
        Nodo bloqueElse = nodoS.hijos.get(5);

        String etqElse = generarEtiqueta("ELSE");
        String etqFinIf = generarEtiqueta("FIN_IF");

        evaluarCondicionLogica(expNodo, etqElse);

        traducirEstructura(bloqueThen);
        emitirSalto("JMP " + etqFinIf, 0xEB, etqFinIf);

        registrarEtiqueta(etqElse);
        traducirEstructura(bloqueElse);

        registrarEtiqueta(etqFinIf);
    }

    private void traducirWhile(Nodo nodoS) {
        Nodo expNodo = nodoS.hijos.get(1);
        Nodo bloqueDo = nodoS.hijos.get(3);

        String etqInicio = generarEtiqueta("WHILE");
        String etqFin = generarEtiqueta("FIN_WHL");

        registrarEtiqueta(etqInicio);
        evaluarCondicionLogica(expNodo, etqFin);

        traducirEstructura(bloqueDo);
        emitirSalto("JMP " + etqInicio, 0xEB, etqInicio);

        registrarEtiqueta(etqFin);
    }

    private void evaluarCondicionLogica(Nodo expNodo, String etqSalidaFalsa) {
        if (expNodo.hijos.size() == 1) {
            String val = obtenerValorExpresion(expNodo);
            if (val.equalsIgnoreCase("true")) val = "1";
            if (val.equalsIgnoreCase("false")) val = "0";

            cargarEnAX(val);
            // CMP AX, 1 -> 3D 01 00
            emitirInstruccion("CMP AX, 1", new int[]{0x3D, 0x01, 0x00});

            String etqVerdadero = generarEtiqueta("VERDADERO");
            emitirSalto("JE " + etqVerdadero, 0x74, etqVerdadero);
            emitirSalto("JMP " + etqSalidaFalsa, 0xEB, etqSalidaFalsa);
            registrarEtiqueta(etqVerdadero);
        } else if (expNodo.hijos.size() >= 5) {
            Nodo expr1 = expNodo.hijos.get(1);
            Nodo opNodo = expNodo.hijos.get(2);
            Nodo expr2 = expNodo.hijos.get(3);

            String val1 = obtenerValorExpresion(expr1);
            String val2 = obtenerValorExpresion(expr2);
            String operador = obtenerSimboloOperador(opNodo).replace("'", "");

            cargarEnAX(val1);
            cargarEnBX(val2);
            // CMP AX, BX -> 39 D8 (d=0, reg=BX(011), r/m=AX(000) -> 11 011 000 = D8)
            emitirInstruccion("CMP AX, BX", new int[]{0x39, 0xD8});

            if (operador.equals("==")) {
                String etqVerdadero = generarEtiqueta("VERDADERO");
                emitirSalto("JE " + etqVerdadero, 0x74, etqVerdadero);
                emitirSalto("JMP " + etqSalidaFalsa, 0xEB, etqSalidaFalsa);
                registrarEtiqueta(etqVerdadero);
            }
        }
    }

    // --- MÉTODOS DE CARGA Y GUARDADO  ---

    private void cargarEnAX(String valor) {
        if (esNumero(valor)) {
            int num = Integer.parseInt(valor);
            // MOV AX, imm16 -> B8 immLo immHi
            emitirInstruccion("MOV AX, " + num, new int[]{0xB8, num & 0xFF, (num >> 8) & 0xFF});
        } else {
            Simbolo sim = tabla.getTabla().get(valor);
            int dir = sim.getDireccion();
            if (sim.getTipo().equalsIgnoreCase("boolean")) {
                // MOV AL, [dir] -> A0 dispLo dispHi
                emitirInstruccion("MOV AL, " + valor, new int[]{0xA0, dir & 0xFF, (dir >> 8) & 0xFF});
                // MOV AH, 0 -> B4 00
                emitirInstruccion("MOV AH, 0", new int[]{0xB4, 0x00});
            } else {
                // MOV AX, [dir] -> A1 dispLo dispHi
                emitirInstruccion("MOV AX, " + valor, new int[]{0xA1, dir & 0xFF, (dir >> 8) & 0xFF});
            }
        }
    }

    private void cargarEnBX(String valor) {
        if (esNumero(valor)) {
            int num = Integer.parseInt(valor);
            // MOV BX, imm16 -> BB immLo immHi
            emitirInstruccion("MOV BX, " + num, new int[]{0xBB, num & 0xFF, (num >> 8) & 0xFF});
        } else {
            Simbolo sim = tabla.getTabla().get(valor);
            int dir = sim.getDireccion();
            if (sim.getTipo().equalsIgnoreCase("boolean")) {
                // MOV BL, [dir] -> 8A 1E dispLo dispHi
                emitirInstruccion("MOV BL, " + valor, new int[]{0x8A, 0x1E, dir & 0xFF, (dir >> 8) & 0xFF});
                // MOV BH, 0 -> B7 00
                emitirInstruccion("MOV BH, 0", new int[]{0xB7, 0x00});
            } else {
                // MOV BX, [dir] -> 8B 1E dispLo dispHi
                emitirInstruccion("MOV BX, " + valor, new int[]{0x8B, 0x1E, dir & 0xFF, (dir >> 8) & 0xFF});
            }
        }
    }

    private void guardarDesdeAX(String idDestino, int dirMem, boolean esBool) {
        if (esBool) {
            // MOV [dir], AL -> A2 dispLo dispHi
            emitirInstruccion("MOV " + idDestino + ", AL", new int[]{0xA2, dirMem & 0xFF, (dirMem >> 8) & 0xFF});
        } else {
            // MOV [dir], AX -> A3 dispLo dispHi
            emitirInstruccion("MOV " + idDestino + ", AX", new int[]{0xA3, dirMem & 0xFF, (dirMem >> 8) & 0xFF});
        }
    }

    // --- FORMATEO Y EMISIÓN DE BYTES ---

    private void emitirInstruccion(String comentarioAsm, int[] bytes) {
        //sb.append("// ").append(comentarioAsm).append("\n");
        String dirBin = toBin16(dirCodigo);
        
        StringBuilder binStr = new StringBuilder();
        StringBuilder hexStr = new StringBuilder();
        
        for (int b : bytes) {
            binStr.append(toBin8(b)).append(" ");
            hexStr.append(String.format("%02X ", b));
        }
        
        sb.append(String.format("%-22s %-64s %s\n", dirBin, binStr.toString().trim(), hexStr.toString().trim()));
        dirCodigo += bytes.length;
    }

    private void emitirSalto(String comentarioAsm, int opcode, String etiquetaDestino) {
       // sb.append("// ").append(comentarioAsm).append("\n");
        String dirBin = toBin16(dirCodigo);
        int dirDespuesDeSalto = dirCodigo + 2; // Opcode (1 byte) + Offset (1 byte)
        
        saltosPendientes.put(dirDespuesDeSalto, etiquetaDestino);
        
        String binStr = toBin8(opcode) + " {BIN_" + dirDespuesDeSalto + "}";
        String hexStr = String.format("%02X {HEX_%d}", opcode, dirDespuesDeSalto);
        
        sb.append(String.format("%-22s %-64s %s\n", dirBin, binStr, hexStr));
        dirCodigo += 2;
    }

    private void registrarEtiqueta(String nombreEtiqueta) {
        direccionesEtiquetas.put(nombreEtiqueta, dirCodigo);
    }

    private String generarEtiqueta(String prefijo) {
        return prefijo + (contadorEtiquetas++);
    }

    // --- UTILIDADES DE CONVERSIÓN BINARIA Y PARSEO ---

    private String toBin16(int val) {
        String bin = String.format("%16s", Integer.toBinaryString(val & 0xFFFF)).replace(' ', '0');
        // Formato agrupado en nibbles: 0000 0000 0000 0000
        return bin.substring(0, 4) + " " + bin.substring(4, 8) + " " + bin.substring(8, 12) + " " + bin.substring(12, 16);
    }

    private String toBin8(int val) {
        String bin = String.format("%8s", Integer.toBinaryString(val & 0xFF)).replace(' ', '0');
        // Formato agrupado en nibbles: 1000 1001
        return bin.substring(0, 4) + " " + bin.substring(4, 8);
    }

    private boolean esNumero(String str) {
        return str != null && str.matches("\\d+");
    }

    private String obtenerValorExpresion(Nodo nodoE) {
        if (!nodoE.hijos.isEmpty()) {
            Nodo hijo = nodoE.hijos.get(0);
            if (hijo.etiqueta.contains("BOOL") && !hijo.hijos.isEmpty()) {
                return extraerValor(hijo.hijos.get(0).etiqueta);
            }
            return extraerValor(hijo.etiqueta);
        }
        return extraerValor(nodoE.etiqueta);
    }

    private String obtenerSimboloOperador(Nodo nodoOp) {
        if (!nodoOp.hijos.isEmpty()) {
            return extraerValor(nodoOp.hijos.get(0).etiqueta);
        }
        return "";
    }

    private String extraerValor(String etiqueta) {
        if (etiqueta.contains("(") && etiqueta.contains(")")) {
            int inicio = etiqueta.indexOf('(') + 1;
            int fin = etiqueta.indexOf(')');
            return etiqueta.substring(inicio, fin);
        }
        return etiqueta;
    }
}