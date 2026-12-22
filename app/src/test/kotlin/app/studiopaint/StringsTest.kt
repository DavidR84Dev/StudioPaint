// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every language file must define exactly the same keys, with the same format placeholders, as the English one. */
class StringsTest {
    private val res = File("src/main/res")

    private fun parse(f: File): Map<String, String> =
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(f.readText()).associate { it.groupValues[1] to it.groupValues[2] }

    private fun placeholders(s: String) = Regex("""%\d\$[sd]""").findAll(s).map { it.value }.sorted().toList()

    private val base get() = parse(File(res, "values/strings.xml")).filterKeys { it != "app_name" }
    private val langs get() = res.listFiles { f -> f.isDirectory && f.name.startsWith("values-") }!!
        .filter { File(it, "strings.xml").exists() }

    @Test fun tenLanguagesIncludingEnglish() {
        assertEquals(9, langs.size)   // plus values/ = English
    }

    @Test fun everyLanguageHasTheSameKeys() {
        for (d in langs) {
            val t = parse(File(d, "strings.xml"))
            assertEquals("keys in ${d.name}", base.keys, t.keys)
        }
    }

    @Test fun placeholdersMatchEnglish() {
        for (d in langs) {
            val t = parse(File(d, "strings.xml"))
            for ((k, en) in base) assertEquals("${d.name}/$k", placeholders(en), placeholders(t.getValue(k)))
        }
    }

    @Test fun noEmptyTranslations() {
        for (d in langs) parse(File(d, "strings.xml")).forEach { (k, v) -> assertTrue("${d.name}/$k", v.isNotBlank()) }
    }
}
