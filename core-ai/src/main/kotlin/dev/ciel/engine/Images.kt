package dev.ciel.engine

import dev.ciel.ai.ProtocolKind
import dev.ciel.ai.ProviderConfig
import dev.ciel.ai.ToolSpec
import dev.ciel.core.http.HttpRequest
import dev.ciel.core.http.HttpTransport
import dev.ciel.core.json.Json
import dev.ciel.core.json.JsonObject
import dev.ciel.core.json.json
import dev.ciel.skills.Schema
import dev.ciel.skills.Skill
import dev.ciel.skills.SkillContext
import dev.ciel.skills.ToolOutcome
import dev.ciel.skills.reqStr
import dev.ciel.skills.str

/** Saves a generated picture where the user can find it (Pictures/Ciel). */
interface ImageStore {
    /** Returns a user-visible location after the file has been written and read back. */
    suspend fun saveImage(fileName: String, mimeType: String, bytes: ByteArray): String
}

data class GeneratedImage(val bytes: ByteArray, val mimeType: String, val provider: String, val model: String)

/**
 * Makes images through a connected provider that offers it: OpenAI (gpt-image-1) or Google
 * Gemini (gemini-2.5-flash-image). Local models (Ollama) cannot make images, so they are skipped.
 */
class ImageGenerator(private val providers: ProviderSource, private val http: HttpTransport) {
    fun candidates(): List<ProviderConfig> = providers.configs().filter { it.enabled }.filter { kindOf(it) != null }
        .sortedBy { if (kindOf(it) == Kind.OPENAI) 0 else 1 }

    enum class Kind { OPENAI, GEMINI }

    fun kindOf(c: ProviderConfig): Kind? = when {
        c.protocol == ProtocolKind.GEMINI_GENERATE_CONTENT || c.baseUrl.contains("generativelanguage.googleapis.com") -> Kind.GEMINI
        c.baseUrl.contains("api.openai.com") -> Kind.OPENAI
        else -> null
    }

    suspend fun generate(prompt: String, size: String = "1024x1024"): GeneratedImage {
        val list = candidates()
        if (list.isEmpty()) throw IllegalStateException("Making images needs an OpenAI or Google Gemini connection. Local models such as Ollama can't create images.")
        var last: Exception? = null
        for (c in list) {
            val key = providers.apiKey(c.id)
            try {
                return when (kindOf(c)) {
                    Kind.OPENAI -> openAi(c, key, prompt, size)
                    Kind.GEMINI -> gemini(c, key, prompt)
                    null -> continue
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { last = e }
        }
        throw IllegalStateException("No connected provider could make the image: ${last?.message?.take(200)}")
    }

    private suspend fun openAi(c: ProviderConfig, key: String?, prompt: String, size: String): GeneratedImage {
        val model = "gpt-image-1"
        val base = c.baseUrl.trimEnd('/')
        val res = http.execute(HttpRequest("$base/images/generations", headers = mapOf("Authorization" to "Bearer ${key.orEmpty()}", "Content-Type" to "application/json"),
            body = json { "model" to model; "prompt" to prompt; "size" to size; "n" to 1 }.toString(), timeoutMillis = 180_000))
        if (!res.isSuccess) throw IllegalStateException("OpenAI said ${res.code}: ${errorText(res.body)}")
        val b64 = Json.parseOrNull(res.body)?.get("data")?.array?.firstOrNull()?.get("b64_json")?.string
            ?: throw IllegalStateException("OpenAI returned no image.")
        return GeneratedImage(java.util.Base64.getDecoder().decode(b64), "image/png", c.displayName, model)
    }

    private suspend fun gemini(c: ProviderConfig, key: String?, prompt: String): GeneratedImage {
        val model = "gemini-2.5-flash-image"
        val base = c.baseUrl.trimEnd('/')
        val body = json {
            "contents" to listOf(json { "parts" to listOf(json { "text" to prompt }) })
            "generationConfig" to json { "responseModalities" to listOf("TEXT", "IMAGE") }
        }
        val res = http.execute(HttpRequest("$base/models/$model:generateContent", headers = mapOf((c.authHeaderName ?: "x-goog-api-key") to key.orEmpty(), "Content-Type" to "application/json"),
            body = body.toString(), timeoutMillis = 180_000))
        if (!res.isSuccess) throw IllegalStateException("Gemini said ${res.code}: ${errorText(res.body)}")
        val parts = Json.parseOrNull(res.body)?.get("candidates")?.array?.firstOrNull()?.get("content")?.get("parts")?.array.orEmpty()
        val inline = parts.firstNotNullOfOrNull { it["inlineData"] ?: it["inline_data"] } ?: throw IllegalStateException("Gemini returned no image.")
        val data = inline["data"]?.string ?: throw IllegalStateException("Gemini returned no image data.")
        return GeneratedImage(java.util.Base64.getDecoder().decode(data), inline["mimeType"]?.string ?: inline["mime_type"]?.string ?: "image/png", c.displayName, model)
    }

    private fun errorText(body: String) = Json.parseOrNull(body)?.get("error")?.let { it["message"]?.string ?: it.string } ?: body.take(200)
}

class ImageSkill(private val generator: ImageGenerator, private val store: ImageStore, private val clock: () -> Long = System::currentTimeMillis) : Skill {
    override val id = "images"
    override val displayName = "Images"
    override val description = "Create pictures from a description with OpenAI or Gemini; saved to Pictures/Ciel."
    override val tools = listOf(
        ToolSpec("generate_image",
            "Create a picture from a detailed description and save it to the user's Pictures/Ciel folder. Uses the user's OpenAI or Gemini connection (this may cost them credits). " +
                "Never make pictures of real people, copyrighted characters or logos.",
            Schema.obj(listOf("prompt"),
                "prompt" to Schema.str("Detailed description of the picture"),
                "shape" to Schema.str("square, portrait or landscape", listOf("square", "portrait", "landscape")))),
    )

    override suspend fun invoke(tool: String, args: JsonObject, ctx: SkillContext): ToolOutcome {
        if (generator.candidates().isEmpty()) return ToolOutcome.fail("Making images needs an OpenAI or Google Gemini connection (Connect tab). Local models can't create images.")
        val size = when (args.str("shape")) { "portrait" -> "1024x1536"; "landscape" -> "1536x1024"; else -> "1024x1024" }
        val img = try { generator.generate(args.reqStr("prompt").take(3000), size) } catch (e: IllegalStateException) { return ToolOutcome.fail(e.message ?: "Image generation failed.") }
        val ext = if (img.mimeType.contains("jpeg")) "jpg" else "png"
        val where = store.saveImage("ciel-${clock()}.$ext", img.mimeType, img.bytes)
        return ToolOutcome.ok("Image created with ${img.provider} (${img.model}) and saved to $where.", verified = true)
    }
}
