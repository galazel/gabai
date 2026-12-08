package com.example.myapplication.ui

import android.util.Patterns
import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil

/**
 * Form validation rules shared by every screen. Each function returns an error message,
 * or null when the value is valid, so screens can pass the result straight to a field's
 * `error` parameter.
 */
object Validators {
    const val MIN_PASSWORD_LENGTH = 8

    fun required(value: String, label: String): String? =
        if (value.isBlank()) "$label is required" else null

    fun name(value: String, label: String = "Name"): String? = when {
        value.isBlank() -> "$label is required"
        value.trim().length < 2 -> "$label must be at least 2 characters"
        value.any { it.isDigit() } -> "$label can't contain numbers"
        else -> null
    }

    fun email(value: String): String? = when {
        value.isBlank() -> "Email is required"
        !Patterns.EMAIL_ADDRESS.matcher(value.trim()).matches() -> "Enter a valid email address"
        else -> null
    }

    /** For sign-in: only checks presence — strength rules apply when the password is created. */
    fun loginPassword(value: String): String? =
        if (value.isEmpty()) "Password is required" else null

    fun newPassword(value: String): String? = when {
        value.isEmpty() -> "Password is required"
        value.length < MIN_PASSWORD_LENGTH -> "Use at least $MIN_PASSWORD_LENGTH characters"
        value.none { it.isLetter() } || value.none { it.isDigit() } -> "Include at least one letter and one number"
        value.any { it.isWhitespace() } -> "Password can't contain spaces"
        else -> null
    }

    /** Optional new password (edit profile): empty means "keep the current one". */
    fun optionalNewPassword(value: String): String? =
        if (value.isEmpty()) null else newPassword(value)

    fun confirmPassword(password: String, confirm: String): String? = when {
        confirm.isEmpty() -> "Confirm your password"
        confirm != password -> "Passwords don't match"
        else -> null
    }

    /** Validates [number] as a real phone number for the selected country ([regionIso], e.g. "PH"). */
    fun phone(number: String, regionIso: String): String? {
        if (number.isBlank()) return "Mobile number is required"
        val util = PhoneNumberUtil.getInstance()
        return try {
            val parsed = util.parse(number, regionIso)
            if (util.isValidNumberForRegion(parsed, regionIso)) null
            else "Enter a valid mobile number for this country"
        } catch (_: NumberParseException) {
            "Enter a valid mobile number"
        }
    }

    /** Formats a valid number as E.164 (e.g. +639171234567), falling back to the raw input. */
    fun toE164(number: String, regionIso: String): String {
        val util = PhoneNumberUtil.getInstance()
        return try {
            util.format(util.parse(number, regionIso), PhoneNumberUtil.PhoneNumberFormat.E164)
        } catch (_: NumberParseException) {
            number.trim()
        }
    }
}
