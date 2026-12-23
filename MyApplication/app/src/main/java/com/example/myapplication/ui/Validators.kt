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
        if (value.isBlank()) tr("{0} is required", label) else null

    fun name(value: String, label: String = tr("Name")): String? = when {
        value.isBlank() -> tr("{0} is required", label)
        value.trim().length < 2 -> tr("{0} must be at least 2 characters", label)
        value.any { it.isDigit() } -> tr("{0} can't contain numbers", label)
        else -> null
    }

    fun email(value: String): String? = when {
        value.isBlank() -> tr("Email is required")
        !Patterns.EMAIL_ADDRESS.matcher(value.trim()).matches() -> tr("Enter a valid email address")
        else -> null
    }

    /** For sign-in: only checks presence — strength rules apply when the password is created. */
    fun loginPassword(value: String): String? =
        if (value.isEmpty()) tr("Password is required") else null

    fun newPassword(value: String): String? = when {
        value.isEmpty() -> tr("Password is required")
        value.length < MIN_PASSWORD_LENGTH -> tr("Use at least {0} characters", MIN_PASSWORD_LENGTH)
        value.none { it.isLetter() } || value.none { it.isDigit() } -> tr("Include at least one letter and one number")
        value.any { it.isWhitespace() } -> tr("Password can't contain spaces")
        else -> null
    }

    /** Optional new password (edit profile): empty means "keep the current one". */
    fun optionalNewPassword(value: String): String? =
        if (value.isEmpty()) null else newPassword(value)

    fun confirmPassword(password: String, confirm: String): String? = when {
        confirm.isEmpty() -> tr("Confirm your password")
        confirm != password -> tr("Passwords don't match")
        else -> null
    }

    /** Validates [number] as a real phone number for the selected country ([regionIso], e.g. "PH"). */
    fun phone(number: String, regionIso: String): String? {
        if (number.isBlank()) return tr("Mobile number is required")
        val util = PhoneNumberUtil.getInstance()
        return try {
            val parsed = util.parse(number, regionIso)
            if (util.isValidNumberForRegion(parsed, regionIso)) null
            else tr("Enter a valid mobile number for this country")
        } catch (_: NumberParseException) {
            tr("Enter a valid mobile number")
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
