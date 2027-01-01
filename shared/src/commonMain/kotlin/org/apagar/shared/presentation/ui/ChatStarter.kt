package org.apagar.shared.presentation.ui

internal data class ChatStarter(val prompt: String, val title: String? = null)

private const val TRIAGE_INSTRUCTIONS =
    "**Triaje clínico simulado**\n" +
        "Actúa como técnico de triaje para derivación rápida. Corrige solo errores de dictado médico. " +
        "Conserva las cifras y los datos clínicos. No inventes información. " +
        "Si un término o valor es ambiguo, consérvalo y añade [?].\n\n" +
        "**Escala de gravedad**\n" +
        "Rojo = emergencia inmediata; Naranja = muy urgente; Amarillo = urgente; Verde = estándar.\n\n" +
        "**Formato obligatorio**\n" +
        "Responde en español con solo estas cuatro líneas. Mantén los títulos en negrita y sustituye " +
        "cada marcador entre corchetes por su valor, sin los corchetes. No añadas explicaciones.\n\n" +
        "**Texto corregido:** [caso completo corregido]\n" +
        "**Gravedad:** [un solo color de la escala]\n" +
        "**Especialista:** [una especialidad o área de atención]\n" +
        "**Motivo clave:** [máximo 8 palabras]\n\n" +
        "**Caso clínico**"

internal val triageExamples = listOf(
    ChatStarter(
        title = "Triaje simulado 1: lesiones en la piel",
        prompt = "$TRIAGE_INSTRUCTIONS\nPaciente femenina de 34 años sin antecedentes de importancia. " +
            "Presenta lesiones en placa eritematosas con descamación blanquecina en codos y rodillas desde hace " +
            "4 meses, prurito leve, sin fiebre ni compromiso articular. Signos vitales estables: PA 118/74 mmHg, " +
            "FC 72 lpm, FR 16 rpm, SatO2 99%, temperatura 36.6 °C.",
    ),
    ChatStarter(
        title = "Triaje simulado 2: dolor en el pecho",
        prompt = "$TRIAGE_INSTRUCTIONS\nPaciente masculino de 58 años, hipertenso y fumador activo. " +
            "Consulta por dolor retroesternal opresivo de 35 minutos de evolución, intensidad 8/10, irradiado " +
            "a mandíbula y brazo izquierdo, acompañado de diaforesis fría y náuseas. Signos vitales: PA 95/60 mmHg, " +
            "FC 112 lpm, FR 24 rpm, SatO2 93% al aire ambiente, temperatura 36.4 °C.",
    ),
)
