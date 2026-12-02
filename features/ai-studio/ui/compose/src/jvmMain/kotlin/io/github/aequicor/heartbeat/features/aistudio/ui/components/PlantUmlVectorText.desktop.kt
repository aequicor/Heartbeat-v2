package io.github.aequicor.heartbeat.features.aistudio.ui.components

import androidx.compose.ui.geometry.Rect
import org.jetbrains.skia.Path
import java.awt.Font
import java.awt.Shape
import java.awt.font.FontRenderContext
import java.awt.font.TextLayout
import java.awt.geom.AffineTransform
import java.awt.geom.PathIterator
import java.io.ByteArrayOutputStream
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.w3c.dom.Element
import org.w3c.dom.Node

private const val SvgNamespace = "http://www.w3.org/2000/svg"
private val OutlineContext = FontRenderContext(null, true, true)

/** Skia's SVG renderer has no font manager. Give it outlines for PlantUML's positioned labels. */
internal fun outlinePlantUmlText(svg: ByteArray): ByteArray? = preparePlantUmlVector(svg)?.first

internal fun preparePlantUmlVector(svg: ByteArray): Pair<ByteArray, PlantUmlGeometry>? = runCatching {
    if (svg.size > 1_500_000) return null
    val builder = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
        setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
    }.newDocumentBuilder()
    val document = svg.inputStream().use(builder::parse)
    val all = document.getElementsByTagName("*")
    if (all.length > 10_000) return null
    for (index in 0 until all.length) {
        val element = all.item(index) as Element
        if (element.namespaceURI != SvgNamespace || element.localName !in PassiveSvgElements) return null
        val attributes = element.attributes
        for (attribute in (0 until attributes.length).map(attributes::item)) {
            val name = (attribute.localName ?: attribute.nodeName).lowercase()
            if (name == "href" && element.localName == "a") {
                element.removeAttributeNode(attribute as org.w3c.dom.Attr)
                continue
            }
            val value = attribute.nodeValue
            if (name.startsWith("on") || name in setOf("href", "src") || "@import" in value.lowercase()) return null
            if (SvgUrl.findAll(value).any { !it.groupValues[1].trim().matches(LocalSvgUrl) }) return null
        }
    }
    val geometry = plantUmlGeometry(document.documentElement)
    val labels = document.getElementsByTagNameNS(SvgNamespace, "text")
    for (index in labels.length - 1 downTo 0) {
        val label = labels.item(index) as Element
        val text = label.textContent
        if (text.isBlank()) {
            label.parentNode.removeChild(label)
            continue
        }
        if ((0 until label.childNodes.length).any { label.childNodes.item(it).nodeType == Node.ELEMENT_NODE }) {
            return null
        }
        val path = document.createElementNS(SvgNamespace, "path")
        path.setAttribute("d", label.outline(text).toSvgPath())
        for (attribute in listOf("fill", "fill-opacity", "stroke", "stroke-width", "opacity", "transform", "style")) {
            if (label.hasAttribute(attribute)) path.setAttribute(attribute, label.getAttribute(attribute))
        }
        label.parentNode.replaceChild(path, label)
    }
    val bytes = ByteArrayOutputStream().use { output ->
        TransformerFactory.newInstance().apply {
            setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
            setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "")
        }.newTransformer().apply {
            setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes")
        }.transform(DOMSource(document), StreamResult(output))
        output.toByteArray()
    }
    bytes.takeIf { it.size <= 8_000_000 }?.let { it to geometry }
}.getOrNull()

private fun Element.outline(text: String): Shape {
    val family = getAttribute("font-family").substringBefore(',').trim(' ', '\'', '"').let {
        when (it.lowercase()) {
            "", "sans-serif" -> Font.SANS_SERIF
            "serif" -> Font.SERIF
            "monospace" -> Font.MONOSPACED
            else -> it
        }
    }
    val weight = getAttribute("font-weight")
    val bold = weight == "bold" || (weight.toIntOrNull() ?: 0) >= 600
    val italic = getAttribute("font-style").let { it == "italic" || it == "oblique" }
    val style = (if (bold) Font.BOLD else Font.PLAIN) or (if (italic) Font.ITALIC else Font.PLAIN)
    val size = getAttribute("font-size").removeSuffix("px").toFloatOrNull() ?: 16f
    val font = Font(family, style, 1).deriveFont(size)
    val layout = TextLayout(text, font, OutlineContext)
    val width = getAttribute("textLength").toFloatOrNull()?.takeIf { it > 0f } ?: layout.advance
    val x = getAttribute("x").toDoubleOrNull() ?: 0.0
    val y = (getAttribute("y").toDoubleOrNull() ?: 0.0) +
        if (getAttribute("dominant-baseline") in setOf("central", "middle")) (layout.ascent - layout.descent) / 2.0 else 0.0
    val start = when (getAttribute("text-anchor")) {
        "middle" -> x - width / 2
        "end" -> x - width
        else -> x
    }
    val transform = AffineTransform.getTranslateInstance(start, y).apply {
        if (layout.advance > 0) scale((width / layout.advance).toDouble(), 1.0)
    }
    return layout.getOutline(transform)
}

private fun Shape.toSvgPath(): String = buildString {
    val iterator = getPathIterator(null)
    val points = FloatArray(6)
    while (!iterator.isDone) {
        val (command, count) = when (iterator.currentSegment(points)) {
            PathIterator.SEG_MOVETO -> 'M' to 2
            PathIterator.SEG_LINETO -> 'L' to 2
            PathIterator.SEG_QUADTO -> 'Q' to 4
            PathIterator.SEG_CUBICTO -> 'C' to 6
            else -> 'Z' to 0
        }
        append(command)
        for (index in 0 until count) {
            if (index > 0) append(' ')
            append(points[index])
        }
        iterator.next()
    }
}

private val SvgUrl = Regex("""(?i)url\s*\(([^)]*)\)""")
private val LocalSvgUrl = Regex("""#[A-Za-z0-9_.:-]+""")
private val PassiveSvgElements = setOf(
    "svg", "g", "defs", "title", "desc", "a", "rect", "line", "circle", "ellipse", "polyline", "polygon",
    "path", "text", "tspan", "linearGradient", "radialGradient", "stop", "clipPath",
)

private fun plantUmlGeometry(root: Element): PlantUmlGeometry {
    val groups = root.getElementsByTagNameNS(SvgNamespace, "g")
    val ids = mutableMapOf<String, String>()
    val elements = mutableListOf<Pair<String, Rect>>()
    val rows = mutableListOf<Pair<Pair<String, String>, Rect>>()
    val links = mutableListOf<Element>()
    for (index in 0 until groups.length) {
        val group = groups.item(index) as Element
        val klass = group.getAttribute("class")
        if (klass == "link") links += group
        if (klass !in setOf("cluster", "entity") || !group.hasUntransformedParents()) continue
        val name = group.getAttribute("data-qualified-name").takeIf(String::isNotEmpty) ?: continue
        val parts = group.childElements()
        val bounds = parts.firstNotNullOfOrNull { it.shapeBounds() } ?: continue
        ids[group.getAttribute("id")] = name
        elements += name to bounds
        val dividers = parts.filter { it.localName == "line" && it.number("y1") == it.number("y2") }
            .mapNotNull { it.number("y1") }.plus(bounds.bottom).distinct().sorted()
        for (label in parts.filter { it.localName == "text" }) {
            val baseline = label.number("y") ?: continue
            val top = dividers.lastOrNull { it < baseline } ?: continue
            val bottom = dividers.firstOrNull { it > baseline } ?: continue
            if (bottom - top > 40f) continue
            val key = label.textContent.trim()
            rows += (name to key) to Rect(bounds.left, top, bounds.right, bottom)
            if (" : " in key) rows += (name to key.substringBefore(" : ")) to Rect(bounds.left, top, bounds.right, bottom)
        }
    }
    val edges = links.mapNotNull { group ->
        if (!group.hasUntransformedParents()) return@mapNotNull null
        val from = ids[group.getAttribute("data-entity-1")] ?: return@mapNotNull null
        val to = ids[group.getAttribute("data-entity-2")] ?: return@mapNotNull null
        val shape = group.childElements().firstOrNull { it.localName == "path" } ?: return@mapNotNull null
        val path = shape.getAttribute("d")
        val bounds = svgPathBounds(path) ?: return@mapNotNull null
        (from to to) to PlantUmlGeometry.Edge(path, bounds, "stroke-dasharray" in shape.getAttribute("style") ||
            shape.hasAttribute("stroke-dasharray"))
    }
    return PlantUmlGeometry(elements.uniqueTargets(), rows.uniqueTargets(), edges.uniqueTargets())
}

private fun <K, V> List<Pair<K, V>>.uniqueTargets(): Map<K, V> =
    groupBy({ it.first }, { it.second }).mapNotNull { (key, values) -> values.singleOrNull()?.let { key to it } }.toMap()

private fun Element.hasUntransformedParents(): Boolean =
    generateSequence(this) { it.parentNode as? Element }.none { it.hasAttribute("transform") }

private fun Element.childElements(): List<Element> =
    (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

private fun Element.number(attr: String): Float? = getAttribute(attr).toFloatOrNull()?.takeIf(Float::isFinite)

private fun Element.shapeBounds(): Rect? {
    val result = when (localName) {
        "rect" -> {
            val x = number("x") ?: 0f
            val y = number("y") ?: 0f
            Rect(x, y, x + (number("width") ?: return null), y + (number("height") ?: return null))
        }
        "circle", "ellipse" -> {
            val x = number("cx") ?: return null
            val y = number("cy") ?: return null
            val rx = number("rx") ?: number("r") ?: return null
            val ry = number("ry") ?: rx
            Rect(x - rx, y - ry, x + rx, y + ry)
        }
        "polygon" -> {
            val coordinates = getAttribute("points").trim().split(Regex("""[,\s]+""")).mapNotNull(String::toFloatOrNull)
            val pairs = coordinates.chunked(2).takeIf { it.isNotEmpty() && it.all { pair -> pair.size == 2 } } ?: return null
            Rect(pairs.minOf { it[0] }, pairs.minOf { it[1] }, pairs.maxOf { it[0] }, pairs.maxOf { it[1] })
        }
        "path" -> svgPathBounds(getAttribute("d"))
        else -> null
    }
    return result?.takeIf { it.width > 0f && it.height > 0f }
}

private fun svgPathBounds(path: String): Rect? = runCatching {
    Path.makeFromSVGString(path).use {
        val b = it.bounds
        Rect(b.left, b.top, b.right, b.bottom)
    }
}.getOrNull()
