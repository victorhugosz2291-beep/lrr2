package com.victorhugosz.lrr.domain

enum class ResponseMode(val key: String, val systemInstruction: String) {
    FAST("FAST", "Responde de forma breve y directa, priorizando la baja latencia."),
    AUTO("AUTO", "Adapta la profundidad y el formato de la respuesta a la solicitud."),
    RESEARCH(
        "RESEARCH",
        "Analiza cuidadosamente la información proporcionada. Responde con estructura, evidencia y límites explícitos; no afirmes haber consultado fuentes externas.",
    ),
    DEEP(
        "DEEP",
        "Dedica atención a resolver problemas complejos. Expón una respuesta clara y sus pasos relevantes, sin afirmar capacidades de razonamiento que no tengas.",
    );

    companion object {
        fun fromKey(key: String): ResponseMode = entries.firstOrNull { it.key == key } ?: AUTO
    }
}
