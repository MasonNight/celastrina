package dev.celastrina.build

/** Follow manifest references through the resource table: resource shrinking can rename file paths. */
object ApkArtwork {
    fun problems(nightly: Boolean, manifest: String, resources: String, entries: Set<String>): List<String> {
        val application = manifest.substringAfter("E: application", "").lineSequence()
            .takeWhile { !it.trimStart().startsWith("E:") }.joinToString("\n")
        val records = Regex("""(?m)^\s*resource\s+(0x[0-9a-fA-F]+)\s+(\S+)""").findAll(resources).toList()
        return listOf(
            "icon" to if (nightly) "drawable/nightly_icon" else "mipmap/ic_launcher",
            "banner" to if (nightly) "drawable/nightly_banner" else "drawable/banner",
        ).mapNotNull { (attribute, expected) ->
            val reference = Regex("""\b$attribute\(0x[0-9a-fA-F]+\)=@(0x[0-9a-fA-F]+)""")
                .find(application)?.groupValues?.get(1)
            val position = records.indexOfFirst { it.groupValues[1].equals(reference, ignoreCase = true) }
            val record = records.getOrNull(position)
            val name = record?.groupValues?.get(2)?.substringAfter(':')
            val values = record?.let { resources.substring(it.range.last + 1, records.getOrNull(position + 1)?.range?.first ?: resources.length) }.orEmpty()
            val packaged = Regex("""\(file\)\s+(\S+)""").findAll(values).any { it.groupValues[1] in entries }
            if (name == expected && packaged) null else "missing or incorrect $expected application $attribute"
        }
    }
}
