package com.sandai.contact

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

data class ContactPayload(
    val name: String,
    val phones: List<String>,
    val email: String,
    val company: String,
    val title: String,
    val notes: String,
) {
    fun hasUsableField(): Boolean {
        return name.isNotEmpty() ||
            phones.isNotEmpty() ||
            email.isNotEmpty() ||
            company.isNotEmpty()
    }

    companion object {
        private const val TAG = "SandaiContact"

        fun parse(payloadJson: String): ContactPayload? {
            return try {
                val json = JSONObject(payloadJson)
                val phones = mutableListOf<String>()
                val phoneArray = json.optJSONArray("phones") ?: JSONArray()
                for (index in 0 until phoneArray.length()) {
                    val phone = phoneArray.optString(index).trim()
                    if (phone.isNotEmpty() && phone !in phones) {
                        phones.add(phone)
                    }
                }
                val singlePhone = json.optString("phone").trim()
                if (singlePhone.isNotEmpty() && singlePhone !in phones) {
                    phones.add(0, singlePhone)
                }
                ContactPayload(
                    name = json.optString("name").trim(),
                    phones = phones,
                    email = json.optString("email").trim(),
                    company = json.optString("company").ifBlank {
                        json.optString("organization")
                    }.trim(),
                    title = json.optString("title").trim(),
                    notes = json.optString("notes").trim(),
                )
            } catch (error: Exception) {
                Log.e(TAG, "Invalid contact payload", error)
                null
            }
        }
    }
}
