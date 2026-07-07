package com.ead.boshi.application.usecases

internal object TemplateVariableRenderer {
    private const val MAX_VARIABLES = 100
    private const val MAX_VARIABLE_NAME_LENGTH = 64
    private const val MAX_VARIABLE_VALUE_LENGTH = 20_000

    private val variableNamePattern = Regex("^[A-Za-z][A-Za-z0-9_.-]{0,63}$")
    private val placeholderPattern = Regex("""\{\{\s*([A-Za-z][A-Za-z0-9_.-]{0,63})\s*}}""")
    private val unresolvedPlaceholderPattern = Regex("""\{\{[^{}]+}}""")

    fun renderText(input: String?, variables: Map<String, String>, fieldName: String): String? =
        render(input, variables, fieldName, escapeHtml = false)

    fun renderHtml(input: String?, variables: Map<String, String>, fieldName: String): String? =
        render(input, variables, fieldName, escapeHtml = true)

    private fun render(
        input: String?,
        variables: Map<String, String>,
        fieldName: String,
        escapeHtml: Boolean
    ): String? {
        validateVariables(variables)
        if (input == null || variables.isEmpty()) return input

        val rendered = placeholderPattern.replace(input) { match ->
            val name = match.groupValues[1]
            val value = variables[name] ?: throw IllegalArgumentException(
                "Missing template variable '$name' for $fieldName"
            )
            if (escapeHtml) value.escapeHtml() else value
        }

        require(!unresolvedPlaceholderPattern.containsMatchIn(rendered)) {
            "Unresolved template placeholder in $fieldName"
        }
        return rendered
    }

    private fun validateVariables(variables: Map<String, String>) {
        require(variables.size <= MAX_VARIABLES) { "Too many template variables" }
        variables.forEach { (name, value) ->
            require(name.length <= MAX_VARIABLE_NAME_LENGTH && name.matches(variableNamePattern)) {
                "Invalid template variable name: $name"
            }
            require(value.length <= MAX_VARIABLE_VALUE_LENGTH) {
                "Template variable '$name' is too long"
            }
        }
    }

    private fun String.escapeHtml(): String = buildString(length) {
        this@escapeHtml.forEach { char ->
            when (char) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }
}
