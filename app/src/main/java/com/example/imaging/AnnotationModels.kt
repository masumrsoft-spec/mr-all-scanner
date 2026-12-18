package com.example.imaging

import org.json.JSONArray
import org.json.JSONObject

data class NormPoint(val x: Float, val y: Float)

data class StrokeAnnotation(
    val id: String,
    val points: List<NormPoint>,
    val colorArgb: Long,
    val strokeWidthNorm: Float,
    val isHighlighter: Boolean
)

data class TextBoxAnnotation(
    val id: String,
    val text: String,
    val xNorm: Float,
    val yNorm: Float,
    val colorArgb: Long,
    val fontSizeSp: Float
)

data class SignatureStampAnnotation(
    val id: String,
    val signaturePath: String,
    val xNorm: Float,
    val yNorm: Float,
    val widthNorm: Float,
    val heightNorm: Float
)

data class WatermarkConfig(
    val text: String = "",
    val colorArgb: Long = 0x4D2563EB,
    val opacity: Float = 0.25f,
    val tiled: Boolean = true
)

data class PageAnnotations(
    val strokes: List<StrokeAnnotation> = emptyList(),
    val textBoxes: List<TextBoxAnnotation> = emptyList(),
    val signatures: List<SignatureStampAnnotation> = emptyList(),
    val watermark: WatermarkConfig? = null
) {
    fun isEmpty(): Boolean =
        strokes.isEmpty() && textBoxes.isEmpty() && signatures.isEmpty() &&
            (watermark == null || watermark.text.isBlank())

    fun toJson(): String {
        if (isEmpty()) return ""
        val root = JSONObject()
        val strokesArr = JSONArray()
        strokes.forEach { s ->
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("color", s.colorArgb)
            obj.put("width", s.strokeWidthNorm.toDouble())
            obj.put("highlighter", s.isHighlighter)
            val ptsArr = JSONArray()
            s.points.forEach { p ->
                ptsArr.put(JSONArray().put(p.x.toDouble()).put(p.y.toDouble()))
            }
            obj.put("pts", ptsArr)
            strokesArr.put(obj)
        }
        root.put("strokes", strokesArr)

        val textArr = JSONArray()
        textBoxes.forEach { t ->
            textArr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("text", t.text)
                    put("x", t.xNorm.toDouble())
                    put("y", t.yNorm.toDouble())
                    put("color", t.colorArgb)
                    put("size", t.fontSizeSp.toDouble())
                }
            )
        }
        root.put("texts", textArr)

        val sigArr = JSONArray()
        signatures.forEach { sg ->
            sigArr.put(
                JSONObject().apply {
                    put("id", sg.id)
                    put("path", sg.signaturePath)
                    put("x", sg.xNorm.toDouble())
                    put("y", sg.yNorm.toDouble())
                    put("w", sg.widthNorm.toDouble())
                    put("h", sg.heightNorm.toDouble())
                }
            )
        }
        root.put("sigs", sigArr)

        watermark?.takeIf { it.text.isNotBlank() }?.let { wm ->
            root.put(
                "watermark",
                JSONObject().apply {
                    put("text", wm.text)
                    put("color", wm.colorArgb)
                    put("opacity", wm.opacity.toDouble())
                    put("tiled", wm.tiled)
                }
            )
        }
        return root.toString()
    }

    companion object {
        fun fromJson(raw: String): PageAnnotations {
            if (raw.isBlank()) return PageAnnotations()
            return try {
                val root = JSONObject(raw)
                val strokes = mutableListOf<StrokeAnnotation>()
                val strokesArr = root.optJSONArray("strokes") ?: JSONArray()
                for (i in 0 until strokesArr.length()) {
                    val o = strokesArr.getJSONObject(i)
                    val ptsArr = o.optJSONArray("pts") ?: JSONArray()
                    val pts = mutableListOf<NormPoint>()
                    for (j in 0 until ptsArr.length()) {
                        val pair = ptsArr.getJSONArray(j)
                        pts.add(NormPoint(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat()))
                    }
                    strokes.add(
                        StrokeAnnotation(
                            id = o.optString("id"),
                            points = pts,
                            colorArgb = o.optLong("color", 0xFFEF4444),
                            strokeWidthNorm = o.optDouble("width", 0.008).toFloat(),
                            isHighlighter = o.optBoolean("highlighter", false)
                        )
                    )
                }

                val texts = mutableListOf<TextBoxAnnotation>()
                val textArr = root.optJSONArray("texts") ?: JSONArray()
                for (i in 0 until textArr.length()) {
                    val o = textArr.getJSONObject(i)
                    texts.add(
                        TextBoxAnnotation(
                            id = o.optString("id"),
                            text = o.optString("text"),
                            xNorm = o.optDouble("x", 0.2).toFloat(),
                            yNorm = o.optDouble("y", 0.2).toFloat(),
                            colorArgb = o.optLong("color", 0xFF0F172A),
                            fontSizeSp = o.optDouble("size", 18.0).toFloat()
                        )
                    )
                }

                val sigs = mutableListOf<SignatureStampAnnotation>()
                val sigArr = root.optJSONArray("sigs") ?: JSONArray()
                for (i in 0 until sigArr.length()) {
                    val o = sigArr.getJSONObject(i)
                    sigs.add(
                        SignatureStampAnnotation(
                            id = o.optString("id"),
                            signaturePath = o.optString("path"),
                            xNorm = o.optDouble("x", 0.35).toFloat(),
                            yNorm = o.optDouble("y", 0.7).toFloat(),
                            widthNorm = o.optDouble("w", 0.32).toFloat(),
                            heightNorm = o.optDouble("h", 0.14).toFloat()
                        )
                    )
                }

                val wmObj = root.optJSONObject("watermark")
                val wm = if (wmObj != null) {
                    WatermarkConfig(
                        text = wmObj.optString("text"),
                        colorArgb = wmObj.optLong("color", 0x4D2563EB),
                        opacity = wmObj.optDouble("opacity", 0.25).toFloat(),
                        tiled = wmObj.optBoolean("tiled", true)
                    )
                } else null

                PageAnnotations(strokes, texts, sigs, wm)
            } catch (_: Exception) {
                PageAnnotations()
            }
        }
    }
}

fun encodeCorners(corners: List<NormPoint>): String {
    val arr = JSONArray()
    corners.forEach { p ->
        arr.put(p.x.toDouble())
        arr.put(p.y.toDouble())
    }
    return arr.toString()
}

fun decodeCorners(json: String): List<NormPoint> {
    return try {
        val arr = JSONArray(json)
        if (arr.length() != 8) defaultCorners()
        else listOf(
            NormPoint(arr.getDouble(0).toFloat(), arr.getDouble(1).toFloat()),
            NormPoint(arr.getDouble(2).toFloat(), arr.getDouble(3).toFloat()),
            NormPoint(arr.getDouble(4).toFloat(), arr.getDouble(5).toFloat()),
            NormPoint(arr.getDouble(6).toFloat(), arr.getDouble(7).toFloat())
        )
    } catch (_: Exception) {
        defaultCorners()
    }
}

fun defaultCorners(): List<NormPoint> = listOf(
    NormPoint(0.10f, 0.10f),
    NormPoint(0.90f, 0.10f),
    NormPoint(0.90f, 0.90f),
    NormPoint(0.10f, 0.90f)
)
