package com.ks.utility.selftest

/**
 * The self-test settings from the environment (D61 section 1). [read] takes the map as a
 * parameter, so a test or an Android host passes its own. [enabled] only when `KS_SELFTEST` is
 * `1` or `true`; a production desktop build ignores it altogether (it does not contain this module).
 */
class SelfTestEnvironment(
    val enabled: Boolean,
    /** `KS_SELFTEST_OUT`: the file the result line is written to. */
    val out: String?,
    /** `KS_SELFTEST_SHOTS`: the folder for failure screenshots. */
    val shots: String?,
    /** `KS_SELFTEST_TIMEOUT` in seconds. */
    val timeoutSeconds: Int,
) {
    companion object {
        const val DEFAULT_TIMEOUT_SECONDS: Int = 180

        /** Throws [IllegalArgumentException] for a timeout that is not a whole number of 1 to 86400 seconds. */
        fun read(env: Map<String, String> = System.getenv()): SelfTestEnvironment {
            val timeout = env["KS_SELFTEST_TIMEOUT"]?.takeIf { it.isNotBlank() }?.let {
                requireNotNull(it.trim().toIntOrNull()?.takeIf { s -> s in 1..86_400 }) { "KS_SELFTEST_TIMEOUT must be 1 to 86400 seconds, not \"$it\"" }
            }
            fun value(name: String) = env[name]?.takeIf { it.isNotBlank() }
            return SelfTestEnvironment(
                enabled = env["KS_SELFTEST"]?.trim().let { it == "1" || it.equals("true", ignoreCase = true) },
                out = value("KS_SELFTEST_OUT"), shots = value("KS_SELFTEST_SHOTS"), timeoutSeconds = timeout ?: DEFAULT_TIMEOUT_SECONDS,
            )
        }
    }
}
