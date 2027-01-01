package org.apagar.shared.presentation.ui

/** A compact card label can stand in for a complete, self-contained prompt. */
internal data class ChatStarter(val label: String, val prompt: String = label)

private const val TRIAGE_INSTRUCTIONS =
    "Actúa como técnico de triage clínico para derivación rápida.\n" +
        "El caso clínico proviene de dictado por voz y puede tener errores de transcripción en términos médicos " +
        "o cifras.\n" +
        "Primero corrige únicamente los errores fonéticos o de transcripción médica sin inventar datos clínicos " +
        "nuevos; si un término o valor es ambiguo, déjalo tal cual y añade [?]. Luego clasifica el caso.\n" +
        "Responde ÚNICAMENTE con las 4 líneas exactas del formato indicado. Prohibido agregar saludos, " +
        "explicaciones, diagnósticos diferenciales, advertencias ni texto adicional.\n\n" +
        "Formato obligatorio:\n" +
        "Texto corregido: [Caso transcrito con términos médicos corregidos]\n" +
        "Gravedad: [Rojo - Emergencia inmediata | Naranja - Muy urgente | Amarillo - Urgente | Verde - Estándar]\n" +
        "Especialista: [Una sola especialidad médica o área de atención]\n" +
        "Motivo clave: [Máximo 8 palabras]"

internal val triageExamples = listOf(
    ChatStarter(
        label = "Triaje simulado 1: lesiones en codos y rodillas en una mujer de 34 años. Incluye instrucciones.",
        prompt = "$TRIAGE_INSTRUCTIONS\n\nPaciente femenina de 34 años sin antecedentes de importancia. " +
            "Presenta lesiones en placa eritematosas con descamación blanquecina en codos y rodillas desde hace " +
            "4 meses, prurito leve, sin fiebre ni compromiso articular. Signos vitales estables: PA 118/74 mmHg, " +
            "FC 72 lpm, FR 16 rpm, SatO2 99%, temperatura 36.6 °C.",
    ),
    ChatStarter(
        label = "Triaje simulado 2: dolor retroesternal opresivo en un hombre de 58 años. Incluye instrucciones.",
        prompt = "$TRIAGE_INSTRUCTIONS\n\nPaciente masculino de 58 años, hipertenso y fumador activo. " +
            "Consulta por dolor retroesternal opresivo de 35 minutos de evolución, intensidad 8/10, irradiado " +
            "a mandíbula y brazo izquierdo, acompañado de diaforesis fría y náuseas. Signos vitales: PA 95/60 mmHg, " +
            "FC 112 lpm, FR 24 rpm, SatO2 93% al aire ambiente, temperatura 36.4 °C.",
    ),
)
