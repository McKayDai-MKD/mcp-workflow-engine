package com.pulse.engine.executor.handlers

/**
 * Minimal `{{key}}` / `{{nested.key}}` template interpolation against the
 * instance context. Unresolvable keys render as the empty string.
 */
object TemplateInterpolator {
    private val placeholder = Regex("\\{\\{\\s*([\\w.:-]+)\\s*\\}\\}")

    fun interpolate(template: String, context: Map<String, Any?>): String {
        return placeholder.replace(template) { match ->
            resolve(context, match.groupValues[1])?.toString() ?: ""
        }
    }

    private fun resolve(context: Map<String, Any?>, path: String): Any? {
        // {{env:VAR}} → 读进程环境变量（供 webhook 节点引用内部密钥/令牌，避免硬编码进工作流定义）
        if (path.startsWith("env:")) {
            return System.getenv(path.removePrefix("env:"))
        }
        var current: Any? = context
        for (part in path.split(".")) {
            @Suppress("UNCHECKED_CAST")
            current = when (current) {
                is Map<*, *> -> (current as Map<String, Any?>)[part]
                else -> return null
            }
        }
        return current
    }
}
