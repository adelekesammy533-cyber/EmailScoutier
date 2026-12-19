package com.example.csv

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.Contact
import com.example.data.model.ContactSource
import com.example.data.model.ContactStatus
import java.io.BufferedReader
import java.io.InputStreamReader

enum class CsvTargetField(val label: String) {
    IGNORE("Ignore Column"),
    EMAIL("Email Address *"),
    FIRST_NAME("First Name"),
    LAST_NAME("Last Name"),
    COMPANY("Company"),
    ROLE("Role / Title"),
    TAGS("Tags")
}

data class ParsedCsvTable(
    val fileName: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val suggestedMapping: Map<Int, CsvTargetField>
)

data class CsvInvalidRow(
    val rowNumber: Int,
    val rawEmail: String,
    val reason: String
)

data class CsvValidationPreview(
    val validContacts: List<Contact>,
    val duplicateEmails: List<String>,
    val invalidRows: List<CsvInvalidRow>,
    val totalDataRows: Int
)

object CsvImportParser {
    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        return trimmed.length in 3..254 && EMAIL_REGEX.matches(trimmed)
    }

    fun parseUri(context: Context, uri: Uri): ParsedCsvTable {
        val fileName = resolveFileName(context, uri)
        val lines = context.contentResolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
        } ?: throw IllegalStateException("Unable to open the selected CSV file.")

        val records = parseCsvText(lines)
        require(records.isNotEmpty()) { "The selected CSV file is empty." }
        val headers = records.first().mapIndexed { idx, h ->
            h.trim().ifBlank { "Column ${idx + 1}" }
        }
        val dataRows = records.drop(1).filter { row -> row.any { it.isNotBlank() } }
        val mapping = suggestMapping(headers)
        return ParsedCsvTable(
            fileName = fileName,
            headers = headers,
            rows = dataRows,
            suggestedMapping = mapping
        )
    }

    fun validateAndBuildContacts(
        table: ParsedCsvTable,
        mapping: Map<Int, CsvTargetField>,
        existingEmails: Set<String>,
        listId: String,
        listName: String
    ): CsvValidationPreview {
        val emailIdx = mapping.entries.firstOrNull { it.value == CsvTargetField.EMAIL }?.key
        val firstIdx = mapping.entries.firstOrNull { it.value == CsvTargetField.FIRST_NAME }?.key
        val lastIdx = mapping.entries.firstOrNull { it.value == CsvTargetField.LAST_NAME }?.key
        val companyIdx = mapping.entries.firstOrNull { it.value == CsvTargetField.COMPANY }?.key
        val roleIdx = mapping.entries.firstOrNull { it.value == CsvTargetField.ROLE }?.key
        val tagsIdx = mapping.entries.firstOrNull { it.value == CsvTargetField.TAGS }?.key

        val validContacts = mutableListOf<Contact>()
        val duplicateEmails = mutableListOf<String>()
        val invalidRows = mutableListOf<CsvInvalidRow>()
        val seenInFile = mutableSetOf<String>()
        val normalizedExisting = existingEmails.map { it.trim().lowercase() }.toSet()

        table.rows.forEachIndexed { index, row ->
            val rowNumber = index + 2
            val rawEmail = emailIdx?.let { row.getOrNull(it)?.trim() }.orEmpty()
            val normalized = rawEmail.lowercase()

            when {
                emailIdx == null -> {
                    invalidRows += CsvInvalidRow(rowNumber, rawEmail, "No column mapped to Email")
                }
                rawEmail.isBlank() -> {
                    invalidRows += CsvInvalidRow(rowNumber, rawEmail, "Missing email address")
                }
                !isValidEmail(normalized) -> {
                    invalidRows += CsvInvalidRow(rowNumber, rawEmail, "Invalid email format")
                }
                normalized in normalizedExisting -> {
                    duplicateEmails += normalized
                }
                !seenInFile.add(normalized) -> {
                    duplicateEmails += normalized
                }
                else -> {
                    val rawTags = tagsIdx?.let { row.getOrNull(it) }.orEmpty()
                    val parsedTags = rawTags.split(",", ";", "|")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .take(10)

                    validContacts += Contact(
                        email = normalized,
                        firstName = firstIdx?.let { row.getOrNull(it)?.trim() }.orEmpty().take(80),
                        lastName = lastIdx?.let { row.getOrNull(it)?.trim() }.orEmpty().take(80),
                        company = companyIdx?.let { row.getOrNull(it)?.trim() }.orEmpty().take(120),
                        role = roleIdx?.let { row.getOrNull(it)?.trim() }.orEmpty().take(120),
                        listId = listId,
                        listName = listName,
                        tags = parsedTags,
                        status = ContactStatus.ACTIVE.name,
                        source = ContactSource.CSV_IMPORT.name
                    )
                }
            }
        }

        return CsvValidationPreview(
            validContacts = validContacts,
            duplicateEmails = duplicateEmails,
            invalidRows = invalidRows,
            totalDataRows = table.rows.size
        )
    }

    private fun suggestMapping(headers: List<String>): Map<Int, CsvTargetField> {
        val used = mutableSetOf<CsvTargetField>()
        return headers.mapIndexed { idx, header ->
            val h = header.lowercase().replace("_", " ").replace("-", " ").trim()
            val candidate = when {
                h.contains("email") || h == "e mail" || h == "mail" -> CsvTargetField.EMAIL
                h.contains("first") || h == "fname" || h == "given name" -> CsvTargetField.FIRST_NAME
                h.contains("last") || h == "lname" || h == "surname" || h == "family name" -> CsvTargetField.LAST_NAME
                h.contains("company") || h.contains("org") || h.contains("business") || h.contains("account") -> CsvTargetField.COMPANY
                h.contains("role") || h.contains("title") || h.contains("position") || h.contains("job") -> CsvTargetField.ROLE
                h.contains("tag") || h.contains("segment") || h.contains("label") -> CsvTargetField.TAGS
                else -> CsvTargetField.IGNORE
            }
            val finalField = if (candidate != CsvTargetField.IGNORE && used.add(candidate)) {
                candidate
            } else {
                CsvTargetField.IGNORE
            }
            idx to finalField
        }.toMap()
    }

    private fun resolveFileName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "contacts.csv"
    }

    private fun parseCsvText(input: String): List<List<String>> {
        val cleaned = input.removePrefix("\uFEFF")
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < cleaned.length) {
            val ch = cleaned[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < cleaned.length && cleaned[i + 1] == '"') {
                            cell.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        cell.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> {
                    currentRow.add(cell.toString())
                    cell.setLength(0)
                }
                ch == '\r' -> {
                    if (i + 1 < cleaned.length && cleaned[i + 1] == '\n') i++
                    currentRow.add(cell.toString())
                    cell.setLength(0)
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                ch == '\n' -> {
                    currentRow.add(cell.toString())
                    cell.setLength(0)
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
