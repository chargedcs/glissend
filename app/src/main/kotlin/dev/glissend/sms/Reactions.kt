package dev.glissend.sms

import dev.glissend.ui.TextMessage

internal enum class StandardReaction(
    val emoji: String,
    val verb: String,
    val removalNoun: String,
) {
    Love("❤️", "Loved", "a heart"),
    Like("👍", "Liked", "a like"),
    Dislike("👎", "Disliked", "a dislike"),
    Laugh("😂", "Laughed at", "a laugh"),
    Emphasize("‼️", "Emphasized", "an emphasis"),
    Question("❓", "Questioned", "a question"),
}

internal val quickReactionEmojis: List<String> = StandardReaction.entries.map { it.emoji }

internal val extraReactionEmojis: List<String> = listOf(
    "🔥", "🎉", "😢", "😮", "🙏", "👏",
    "💯", "😍", "🤔", "🫡", "✨", "💀",
)

internal data class MessageReaction(
    val emoji: String,
    val reactorId: String,
    val outgoing: Boolean,
)

internal data class ResolvedThread(
    val visibleMessages: List<TextMessage>,
    val reactionsByMessageKey: Map<Long, List<MessageReaction>>,
)

private val verbToEmoji: Map<String, String> = StandardReaction.entries.associate { it.verb.lowercase() to it.emoji }
private val removalToEmoji: Map<String, String> = StandardReaction.entries.associate { it.removalNoun.lowercase() to it.emoji }

private val mediaTargetPhrase = Regex("^(an image|a photo|a video|a gif|an attachment|a movie|a link)$", RegexOption.IGNORE_CASE)
private val standardAddPattern = Regex(
    "^(Loved|Liked|Disliked|Laughed at|Emphasized|Questioned)\\s+(?:[\u201C\"](.*)[\u201D\"]|(an image|a photo|a video|a gif|an attachment|a movie|a link))$",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val standardRemovePattern = Regex(
    "^Removed\\s+(a heart|a like|a dislike|a laugh|an emphasis|a question)\\s+from\\s+(?:[\u201C\"](.*)[\u201D\"]|(an image|a photo|a video|a gif|an attachment|a movie|a link))$",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val customReactAddPattern = Regex(
    "^Reacted\\s+(\\S+)\\s+to\\s+(?:[\u201C\"](.*)[\u201D\"]|(an image|a photo|a video|a gif|an attachment|a movie|a link))$",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val customReactRemovePattern = Regex(
    "^Removed\\s+(\\S+)\\s+from\\s+(?:[\u201C\"](.*)[\u201D\"]|(an image|a photo|a video|a gif|an attachment|a movie|a link))$",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val bareEmojiAddPattern = Regex(
    "^([^\\w\\s]{1,8})\\s+to\\s+(?:[\u201C\"](.*)[\u201D\"]|(an image|a photo|a video|a gif|an attachment|a movie|a link))$",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)

private data class ParsedReaction(
    val emoji: String,
    val quotedText: String?,
    val isMedia: Boolean,
    val removing: Boolean,
)

private fun TextMessage.reactionKey(): Long = if (mms) -id else id

internal fun encodeReactionText(emoji: String, target: TextMessage, removing: Boolean): String {
    val standard = StandardReaction.entries.firstOrNull { it.emoji == emoji }
    val targetIsMedia = target.captionlessMedia && target.imageParts.isNotEmpty()
    val quote = if (targetIsMedia) null else {
        val raw = target.body.trim().replace('\n', ' ')
        if (raw.length > 100) "${raw.take(100)}…" else raw
    }
    return when {
        removing && standard != null && quote != null -> "Removed ${standard.removalNoun} from \u201C$quote\u201D"
        removing && standard != null -> "Removed ${standard.removalNoun} from an image"
        removing && quote != null -> "Removed $emoji from \u201C$quote\u201D"
        removing -> "Removed $emoji from an image"
        standard != null && quote != null -> "${standard.verb} \u201C$quote\u201D"
        standard != null -> "${standard.verb} an image"
        quote != null -> "Reacted $emoji to \u201C$quote\u201D"
        else -> "Reacted $emoji to an image"
    }
}

private fun parseReaction(body: String): ParsedReaction? {
    val text = body.trim()
    if (text.isEmpty() || text.length > 400) return null

    standardAddPattern.matchEntire(text)?.let { match ->
        val verb = match.groupValues[1].lowercase()
        val emoji = verbToEmoji[verb] ?: return null
        val quoted = match.groupValues[2].takeIf { match.groups[2] != null }
        val media = match.groups[3] != null
        return ParsedReaction(emoji, quoted, isMedia = media, removing = false)
    }
    standardRemovePattern.matchEntire(text)?.let { match ->
        val noun = match.groupValues[1].lowercase()
        val emoji = removalToEmoji[noun] ?: return null
        val quoted = match.groupValues[2].takeIf { match.groups[2] != null }
        val media = match.groups[3] != null
        return ParsedReaction(emoji, quoted, isMedia = media, removing = true)
    }
    customReactAddPattern.matchEntire(text)?.let { match ->
        val emoji = match.groupValues[1]
        if (emoji.all { it.isLetterOrDigit() }) return null
        val quoted = match.groupValues[2].takeIf { match.groups[2] != null }
        val media = match.groups[3] != null
        return ParsedReaction(emoji, quoted, isMedia = media, removing = false)
    }
    customReactRemovePattern.matchEntire(text)?.let { match ->
        val emoji = match.groupValues[1]
        if (emoji.all { it.isLetterOrDigit() }) return null
        val quoted = match.groupValues[2].takeIf { match.groups[2] != null }
        val media = match.groups[3] != null
        return ParsedReaction(emoji, quoted, isMedia = media, removing = true)
    }
    bareEmojiAddPattern.matchEntire(text)?.let { match ->
        val emoji = match.groupValues[1]
        val quoted = match.groupValues[2].takeIf { match.groups[2] != null }
        val media = match.groups[3] != null
        if (quoted != null || (media && mediaTargetPhrase.matches(match.groupValues[3]))) {
            return ParsedReaction(emoji, quoted, isMedia = media, removing = false)
        }
    }
    return null
}

private fun matchesTarget(reaction: ParsedReaction, candidate: TextMessage): Boolean {
    if (reaction.isMedia) {
        return candidate.imageParts.isNotEmpty() || candidate.mms
    }
    val rawQuote = reaction.quotedText?.trim() ?: return false
    val body = candidate.body.trim().replace('\n', ' ')
    if (body == rawQuote) return true
    if (rawQuote.endsWith("…") || rawQuote.endsWith("...")) {
        val prefix = rawQuote.removeSuffix("…").removeSuffix("...").trimEnd()
        if (prefix.length >= 3 && body.startsWith(prefix)) return true
    }
    return false
}

internal fun resolveThreadReactions(messages: List<TextMessage>): ResolvedThread {
    if (messages.isEmpty()) return ResolvedThread(emptyList(), emptyMap())
    // Provider returns newest first; process oldest to newest so reactions match earlier messages.
    val chronological = messages.asReversed()
    val visible = mutableListOf<TextMessage>()
    // targetKey -> (reactorId -> MessageReaction)
    val reactionMap = mutableMapOf<Long, LinkedHashMap<String, MessageReaction>>()

    for (message in chronological) {
        val parsed = if (message.imageParts.isEmpty() && !message.downloadable) parseReaction(message.body) else null
        if (parsed != null) {
            val target = visible.asReversed().firstOrNull { matchesTarget(parsed, it) }
            if (target != null) {
                val targetKey = target.reactionKey()
                val reactorId = if (message.outgoing) "me" else (message.senderAddress ?: "them")
                val entries = reactionMap.getOrPut(targetKey) { linkedMapOf() }
                if (parsed.removing) {
                    val existing = entries[reactorId]
                    if (existing == null || existing.emoji == parsed.emoji) {
                        entries.remove(reactorId)
                    }
                    if (entries.isEmpty()) reactionMap.remove(targetKey)
                } else {
                    entries[reactorId] = MessageReaction(parsed.emoji, reactorId, message.outgoing)
                }
                continue
            }
        }
        visible.add(message)
    }

    val resultReactions = reactionMap.mapValues { it.value.values.toList() }
    return ResolvedThread(visible.asReversed(), resultReactions)
}
