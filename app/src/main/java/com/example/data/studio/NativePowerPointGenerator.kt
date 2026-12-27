package com.example.data.studio

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class DeckTheme(
    val label: String,
    val bgHex: String,
    val surfaceHex: String,
    val titleHex: String,
    val bodyHex: String,
    val accentHex: String,
    val previewBgArgb: Long,
    val previewAccentArgb: Long
) {
    OBSIDIAN_GOLD(
        "Obsidian Gold",
        "0D1117", "161B26", "F3F5FA", "C5CEDE", "E5C168",
        0xFF0D1117L, 0xFFE5C168L
    ),
    ROYAL_COBALT(
        "Royal Cobalt",
        "0F1B33", "182A4F", "FFFFFF", "D4E1FA", "5B8CFF",
        0xFF0F1B33L, 0xFF5B8CFFL
    ),
    EMERALD_MODERN(
        "Emerald Slate",
        "0B1F1A", "13332B", "F0FDF9", "CBE8DE", "3FD097",
        0xFF0B1F1AL, 0xFF3FD097L
    ),
    EDITORIAL_LIGHT(
        "Editorial Ivory",
        "F7F6F2", "FFFFFF", "111827", "374151", "B45309",
        0xFFF7F6F2L, 0xFFB45309L
    )
}

data class SlideItem(
    val slideNumber: Int,
    val heading: String,
    val subtitle: String = "",
    val bullets: List<String> = emptyList(),
    val kpiHighlight: String = ""
)

data class GeneratedDeckResult(
    val file: File,
    val slides: List<SlideItem>,
    val theme: DeckTheme,
    val engineLabel: String
)

/**
 * 100% Native On-Device OOXML PowerPoint (.pptx) Engine (zero Gemini, zero quota limits).
 * Organizes user talking points into a valid OpenXML presentation compatible with
 * Microsoft PowerPoint, Google Slides, Keynote, and LibreOffice.
 */
object NativePowerPointGenerator {

    suspend fun generatePptx(
        context: Context,
        title: String,
        topicPrompt: String,
        audience: String,
        slideCount: Int,
        theme: DeckTheme
    ): GeneratedDeckResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "PiersonGPT Presentation" }
        val cleanAudience = audience.trim().ifBlank { "Executive Leadership" }
        val safeCount = slideCount.coerceIn(4, 12)
        val slides = buildNativeSlides(cleanTitle, topicPrompt.trim(), cleanAudience, safeCount)

        val outDir = File(context.filesDir, "creations/decks").apply { mkdirs() }
        val safeName = cleanTitle.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .take(28)
            .ifBlank { "presentation" }
        val file = File(outDir, "piersongpt_${safeName}_${System.currentTimeMillis()}.pptx")

        ZipOutputStream(FileOutputStream(file)).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", contentTypesXml(slides.size))
            writeZipEntry(zip, "_rels/.rels", rootRelsXml())
            writeZipEntry(zip, "ppt/presentation.xml", presentationXml(slides.size))
            writeZipEntry(zip, "ppt/_rels/presentation.xml.rels", presentationRelsXml(slides.size))
            writeZipEntry(zip, "ppt/theme/theme1.xml", themeXml(theme))
            writeZipEntry(zip, "ppt/slideMasters/slideMaster1.xml", slideMasterXml(theme))
            writeZipEntry(zip, "ppt/slideMasters/_rels/slideMaster1.xml.rels", slideMasterRelsXml())
            writeZipEntry(zip, "ppt/slideLayouts/slideLayout1.xml", slideLayoutXml())
            writeZipEntry(zip, "ppt/slideLayouts/_rels/slideLayout1.xml.rels", slideLayoutRelsXml())

            slides.forEachIndexed { idx, slide ->
                val num = idx + 1
                writeZipEntry(zip, "ppt/slides/slide$num.xml", buildSlideXml(slide, idx == 0, slides.size, theme))
                writeZipEntry(zip, "ppt/slides/_rels/slide$num.xml.rels", slideRelsXml())
            }
        }

        GeneratedDeckResult(
            file = file,
            slides = slides,
            theme = theme,
            engineLabel = "On-Device OOXML PPTX (${theme.label})"
        )
    }

    private fun buildNativeSlides(
        title: String,
        topicPrompt: String,
        audience: String,
        slideCount: Int
    ): List<SlideItem> {
        val dateStr = SimpleDateFormat("MMMM yyyy", Locale.US).format(Date())
        val talkingPoints = topicPrompt
            .split(Regex("[\\n,;]+"))
            .map { it.trim().trimStart('-', '*', '•', ' ') }
            .filter { it.isNotBlank() }
            .ifEmpty { listOf(title) }

        val slides = mutableListOf<SlideItem>()

        // Slide 1: Cover
        slides.add(
            SlideItem(
                slideNumber = 1,
                heading = title,
                subtitle = "Prepared for $audience · $dateStr",
                bullets = talkingPoints.take(3),
                kpiHighlight = "COVER"
            )
        )

        val middleCount = (slideCount - 2).coerceAtLeast(2)
        val sectionTemplates = listOf(
            "Core Context & Drivers" to "STRATEGY",
            "Key Talking Points" to "INSIGHTS",
            "Execution Blueprint" to "DELIVERY",
            "Metrics & Milestones" to "OUTCOMES",
            "Operational Priorities" to "FOCUS",
            "Risk Mitigation" to "GOVERNANCE",
            "Resource Plan" to "CAPACITY",
            "Implementation Phases" to "ROADMAP"
        )

        for (i in 0 until middleCount) {
            val point = talkingPoints[i % talkingPoints.size]
            val (defaultHeading, kpi) = sectionTemplates[i % sectionTemplates.size]
            val slideHeading = if (i < talkingPoints.size && talkingPoints.size >= 3) {
                point.take(52)
            } else {
                defaultHeading
            }
            val nextPoint = talkingPoints[(i + 1) % talkingPoints.size]
            slides.add(
                SlideItem(
                    slideNumber = i + 2,
                    heading = slideHeading,
                    subtitle = "$title · Section ${i + 1}",
                    bullets = listOf(
                        "Primary Focus: $point",
                        "Alignment for $audience with clear deliverable ownership",
                        "Connected Initiative: $nextPoint"
                    ).distinct(),
                    kpiHighlight = kpi
                )
            )
        }

        // Final Slide: Next Steps & Q&A
        slides.add(
            SlideItem(
                slideNumber = slideCount,
                heading = "Next Steps & Discussion",
                subtitle = "Action Plan for $audience",
                bullets = listOf(
                    "Confirm scope and priority sequence for \"$title\"",
                    "Assign phase owners and milestone review dates",
                    "Open floor for $audience questions & feedback"
                ),
                kpiHighlight = "ACTION PLAN"
            )
        )

        return slides
    }

    private fun writeZipEntry(zip: ZipOutputStream, path: String, xml: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(xml.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun esc(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun contentTypesXml(slideCount: Int): String {
        val overrides = (1..slideCount).joinToString("\n") { i ->
            """  <Override PartName="/ppt/slides/slide$i.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
  <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
  <Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>
$overrides
</Types>"""
    }

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

    private fun presentationXml(slideCount: Int): String {
        val sldIds = (1..slideCount).joinToString("\n") { i ->
            """    <p:sldId id="${255 + i}" r:id="rId${i + 1}"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:sldMasterIdLst>
    <p:sldMasterId id="2147483648" r:id="rId1"/>
  </p:sldMasterIdLst>
  <p:sldIdLst>
$sldIds
  </p:sldIdLst>
  <p:sldSz cx="12192000" cy="6858000"/>
  <p:notesSz cx="6858000" cy="9144000"/>
</p:presentation>"""
    }

    private fun presentationRelsXml(slideCount: Int): String {
        val slideRels = (1..slideCount).joinToString("\n") { i ->
            """  <Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$i.xml"/>"""
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>
$slideRels
</Relationships>"""
    }

    private fun slideMasterRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
</Relationships>"""

    private fun slideLayoutRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
</Relationships>"""

    private fun slideRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
</Relationships>"""

    private fun slideMasterXml(theme: DeckTheme): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="${theme.bgHex}"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
    </p:spTree>
  </p:cSld>
  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
</p:sldMaster>"""

    private fun slideLayoutXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" type="blank" preserve="1">
  <p:cSld name="Blank">
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
    </p:spTree>
  </p:cSld>
</p:sldLayout>"""

    private fun themeXml(theme: DeckTheme): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="PiersonTheme">
  <a:themeElements>
    <a:clrScheme name="PiersonColors">
      <a:dk1><a:srgbClr val="111827"/></a:dk1>
      <a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>
      <a:dk2><a:srgbClr val="${theme.surfaceHex}"/></a:dk2>
      <a:lt2><a:srgbClr val="F3F5FA"/></a:lt2>
      <a:accent1><a:srgbClr val="${theme.accentHex}"/></a:accent1>
      <a:accent2><a:srgbClr val="5B8CFF"/></a:accent2>
      <a:accent3><a:srgbClr val="3FD097"/></a:accent3>
      <a:accent4><a:srgbClr val="F59E0B"/></a:accent4>
      <a:accent5><a:srgbClr val="8B5CF6"/></a:accent5>
      <a:accent6><a:srgbClr val="EC4899"/></a:accent6>
      <a:hlink><a:srgbClr val="5B8CFF"/></a:hlink>
      <a:folHlink><a:srgbClr val="9CA3AF"/></a:folHlink>
    </a:clrScheme>
    <a:fontScheme name="PiersonFonts">
      <a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>
      <a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont>
    </a:fontScheme>
    <a:fmtScheme name="PiersonFmt">
      <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
      <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
      <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
      <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
    </a:fmtScheme>
  </a:themeElements>
</a:theme>"""

    private fun buildSlideXml(
        slide: SlideItem,
        isCover: Boolean,
        totalSlides: Int,
        theme: DeckTheme
    ): String {
        val bulletParagraphs = slide.bullets.joinToString("\n") { bullet ->
            """          <a:p>
            <a:pPr marL="285750" indent="-285750" spcAft="14000"><a:buChar char="▪"/></a:pPr>
            <a:r><a:rPr lang="en-US" sz="2000"><a:solidFill><a:srgbClr val="${theme.bodyHex}"/></a:solidFill></a:rPr><a:t>${esc(bullet)}</a:t></a:r>
          </a:p>"""
        }

        val titleY = if (isCover) 1950000 else 640000
        val titleSize = if (isCover) 4400 else 3200
        val subY = if (isCover) 3400000 else 1550000
        val bodyY = if (isCover) 4350000 else 2250000

        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
  <p:cSld>
    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="${theme.bgHex}"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>

      <p:sp>
        <p:nvSpPr><p:cNvPr id="2" name="AccentBar"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="0" y="0"/><a:ext cx="12192000" cy="115000"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
          <a:solidFill><a:srgbClr val="${theme.accentHex}"/></a:solidFill>
        </p:spPr>
      </p:sp>

      <p:sp>
        <p:nvSpPr><p:cNvPr id="3" name="CardBg"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="685800" y="420000"/><a:ext cx="10820400" cy="5850000"/></a:xfrm>
          <a:prstGeom prst="roundRect"><a:avLst/></a:prstGeom>
          <a:solidFill><a:srgbClr val="${theme.surfaceHex}"/></a:solidFill>
        </p:spPr>
      </p:sp>

      <p:sp>
        <p:nvSpPr><p:cNvPr id="4" name="Title"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="1080000" y="$titleY"/><a:ext cx="8800000" cy="1050000"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
          <a:noFill/>
        </p:spPr>
        <p:txBody>
          <a:bodyPr wrap="square"/>
          <a:lstStyle/>
          <a:p>
            <a:r><a:rPr lang="en-US" sz="$titleSize" b="1"><a:solidFill><a:srgbClr val="${theme.titleHex}"/></a:solidFill></a:rPr><a:t>${esc(slide.heading)}</a:t></a:r>
          </a:p>
        </p:txBody>
      </p:sp>

      <p:sp>
        <p:nvSpPr><p:cNvPr id="5" name="Subtitle"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="1080000" y="$subY"/><a:ext cx="9200000" cy="540000"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
          <a:noFill/>
        </p:spPr>
        <p:txBody>
          <a:bodyPr wrap="square"/>
          <a:lstStyle/>
          <a:p>
            <a:r><a:rPr lang="en-US" sz="1800" b="1"><a:solidFill><a:srgbClr val="${theme.accentHex}"/></a:solidFill></a:rPr><a:t>${esc(slide.subtitle)}</a:t></a:r>
          </a:p>
        </p:txBody>
      </p:sp>

      <p:sp>
        <p:nvSpPr><p:cNvPr id="6" name="Bullets"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="1080000" y="$bodyY"/><a:ext cx="9900000" cy="3600000"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
          <a:noFill/>
        </p:spPr>
        <p:txBody>
          <a:bodyPr wrap="square"/>
          <a:lstStyle/>
$bulletParagraphs
        </p:txBody>
      </p:sp>

      <p:sp>
        <p:nvSpPr><p:cNvPr id="7" name="Footer"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
        <p:spPr>
          <a:xfrm><a:off x="685800" y="6360000"/><a:ext cx="10820400" cy="360000"/></a:xfrm>
          <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
          <a:noFill/>
        </p:spPr>
        <p:txBody>
          <a:bodyPr/>
          <a:lstStyle/>
          <a:p>
            <a:r><a:rPr lang="en-US" sz="1100"><a:solidFill><a:srgbClr val="${theme.bodyHex}"/></a:solidFill></a:rPr><a:t>PiersonGPT Studio  ·  Slide ${slide.slideNumber} of $totalSlides  ·  ${esc(slide.kpiHighlight)}</a:t></a:r>
          </a:p>
        </p:txBody>
      </p:sp>
    </p:spTree>
  </p:cSld>
</p:sld>"""
    }
}
