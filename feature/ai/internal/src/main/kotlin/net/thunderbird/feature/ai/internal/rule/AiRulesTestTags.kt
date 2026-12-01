package net.thunderbird.feature.ai.internal.rule

internal object AiRulesTestTags {
    const val NEW = "AiRulesNew"
    const val TEST = "AiRulesTest"
    const val HISTORY = "AiRulesHistory"
    const val TEXT = "AiRulesText"
    const val INTERPRET = "AiRulesInterpret"
    const val SAVE = "AiRulesSave"
    const val WARNING = "AiRulesWarning"
    const val MESSAGE = "AiRulesMessage"

    fun rule(id: String): String = "AiRulesRule-$id"

    fun ruleSwitch(id: String): String = "AiRulesRuleSwitch-$id"

    fun edit(id: String): String = "AiRulesEdit-$id"

    fun delete(id: String): String = "AiRulesDelete-$id"

    fun undo(id: String): String = "AiRulesUndo-$id"

    fun history(id: String): String = "AiRulesHistory-$id"
}
