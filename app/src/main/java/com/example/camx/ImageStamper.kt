package com.example.camx

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.ByteArrayOutputStream

object ImageStamper {

    fun stampImage(
        originalImageBytes: ByteArray,
        gps: String,
        timeInfo: String,
        licensePlate: String // <--- NOVO CAMPO
    ): ByteArray {
        val options = BitmapFactory.Options().apply { inMutable = true }
        val bitmap = BitmapFactory.decodeByteArray(originalImageBytes, 0, originalImageBytes.size, options)

        val canvas = Canvas(bitmap)
        val width = bitmap.width
        val height = bitmap.height

        // Configuração de Tamanhos
        val fontSizePx = height * 0.02f
        val paddingPx = fontSizePx * 0.8f
        val lineHeightPx = fontSizePx * 1.2f

        // Fundo Preto Transparente
        val bgPaint = Paint().apply {
            color = Color.BLACK
            alpha = 180
            style = Paint.Style.FILL
        }

        // Texto Normal (Branco)
        val textPaint = Paint().apply {
            color = Color.WHITE
            textSize = fontSizePx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            isAntiAlias = true
        }

        // Texto da Matrícula (Amarelo e Maior)
        val platePaint = Paint().apply {
            color = Color.YELLOW
            textSize = fontSizePx * 1.5f // 50% maior
            typeface = Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD)
            isAntiAlias = true
        }

        // Preparar o texto da Matrícula
        val plateText = if (licensePlate.isBlank()) "SEM MATRÍCULA" else "🚗 $licensePlate"

        // Dados Técnicos
        val techLines = listOf(
            "📍 $gps",
            "🕒 $timeInfo",
            "🛡️ RENT-A-CAR PROOF"
        )

        // Calcular altura da caixa (incluindo a linha extra da matrícula que é mais alta)
        val plateHeight = lineHeightPx * 1.5f
        val boxHeight = plateHeight + (techLines.size * lineHeightPx) + (paddingPx * 2)
        val boxTop = height - boxHeight

        // Desenhar Fundo
        canvas.drawRect(0f, boxTop, width.toFloat(), height.toFloat(), bgPaint)

        // 1. Desenhar a Matrícula (Primeira linha, em destaque)
        var currentTextY = boxTop + paddingPx + (fontSizePx * 1.5f)
        canvas.drawText(plateText, paddingPx, currentTextY, platePaint)

        // 2. Desenhar o resto (GPS, Hora)
        currentTextY += (lineHeightPx * 0.5f) // Espaço extra

        techLines.forEach { line ->
            currentTextY += lineHeightPx
            canvas.drawText(line, paddingPx, currentTextY, textPaint)
        }

        val outputStream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 95, outputStream)
        bitmap.recycle()

        return outputStream.toByteArray()
    }
}