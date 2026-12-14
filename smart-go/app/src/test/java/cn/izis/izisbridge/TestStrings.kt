package cn.izis.izisbridge

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private val strings by lazy {
    val entries = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/res/values/strings.xml")).getElementsByTagName("string")
    (0 until entries.length).associate { index ->
        val entry = entries.item(index)
        val name = entry.attributes.getNamedItem("name").nodeValue
        R.string::class.java.getField(name).getInt(null) to entry.textContent.trim('"').replace("\\n", "\n")
    }
}

internal fun english(id: Int) = strings.getValue(id)
