package com.example.myapplication.data

import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale

data class CountryCode(val iso: String, val name: String, val dialCode: String, val flag: String)

private val cachedCountries: List<CountryCode> by lazy {
    val phoneUtil = PhoneNumberUtil.getInstance()
    phoneUtil.supportedRegions.map { region ->
        val code = phoneUtil.getCountryCodeForRegion(region)
        val name = runCatching { Locale.Builder().setRegion(region).build().displayCountry }.getOrDefault(region)
        val flag = region.uppercase().map { char ->
            Character.toChars(0x1F1E6 - 'A'.code + char.code).concatToString()
        }.joinToString("")
        CountryCode(iso = region, name = name, dialCode = "+$code", flag = flag)
    }.sortedBy { it.name }
}

fun getAllCountryCodes(): List<CountryCode> = cachedCountries
