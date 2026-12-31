package com.emreaydindev.itudiary.data

import com.emreaydindev.itudiary.data.model.AppState
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A campus building's position.
 *
 * [approximate] is true for every bundled entry: they are estimates of the building's place on the
 * Ayazaga campus, not surveyed points. The user can replace one by standing in the building
 * and choosing "Use my current position" in Settings, which clears the flag.
 */
data class BuildingPlace(
    val code: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val approximate: Boolean = true,
)

object Buildings {
    /** Codes and names follow ITU Helper's building_codes.psv. Positions are unverified estimates. */
    val ayazaga: List<BuildingPlace> = listOf(
        BuildingPlace("BBF", "Bilgisayar ve Bilişim Fakültesi", 41.1048, 29.0237),
        BuildingPlace("BBB", "Bilgisayar ve Bilişim Binası", 41.1048, 29.0237),
        BuildingPlace("EEB", "Elektrik-Elektronik Binası", 41.1046, 29.0252),
        BuildingPlace("MED", "Merkezi Derslik A Binası", 41.1060, 29.0228),
        BuildingPlace("MEDB", "Merkezi Derslik B Binası (Gölet Derslik Binası)", 41.1026, 29.0214),
        BuildingPlace("MEDC", "Merkezi Derslik C Binası", 41.1063, 29.0222),
        BuildingPlace("INB", "İnşaat Binası", 41.1052, 29.0200),
        BuildingPlace("MDB", "Maden Binası", 41.1062, 29.0258),
        BuildingPlace("KMB", "Kimya-Metalürji Binası", 41.1070, 29.0248),
        BuildingPlace("FEB", "Fen-Edebiyat Binası", 41.1066, 29.0238),
        BuildingPlace("UUB", "Uçak ve Uzay Bilimleri Binası", 41.1025, 29.0265),
        BuildingPlace("GDB", "Gemi İnşaatı ve Deniz Bilimleri Binası", 41.1032, 29.0272),
        BuildingPlace("BEB", "Bilişim Enstitüsü Binası", 41.1042, 29.0230),
        BuildingPlace("DEP", "Deprem Mühendisliği ve Afet Yönetimi Enstitü Binası", 41.1050, 29.0208),
    )

    /** Distance at which the user counts as being at a building. Generous because positions are approximate. */
    const val APPROXIMATE_RADIUS_M = 220.0
    const val CORRECTED_RADIUS_M = 120.0

    fun find(code: String, state: AppState): BuildingPlace? {
        val key = codeKey(code)
        if (key.isEmpty()) return null
        val bundled = ayazaga.firstOrNull { it.code == key }
        val fix = state.buildingFixes.firstOrNull { it.code == key }
        return if (fix != null) {
            BuildingPlace(key, bundled?.name ?: key, fix.latitude, fix.longitude, approximate = false)
        } else {
            bundled
        }
    }
}

fun BuildingPlace.radius(): Double = if (approximate) Buildings.APPROXIMATE_RADIUS_M else Buildings.CORRECTED_RADIUS_M

/** True if a position reading with the given accuracy is consistent with being at the building. */
fun BuildingPlace.contains(latitude: Double, longitude: Double, accuracyMeters: Double): Boolean {
    // A reading this vague says nothing about which building it is.
    if (accuracyMeters > 300) return false
    return distanceMeters(this.latitude, this.longitude, latitude, longitude) <= radius() + min(accuracyMeters, 100.0)
}

fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    fun rad(deg: Double) = deg * PI / 180
    val a = sin(rad(lat2 - lat1) / 2).let { it * it } +
        cos(rad(lat1)) * cos(rad(lat2)) * sin(rad(lon2 - lon1) / 2).let { it * it }
    return 2 * 6_371_000.0 * asin(sqrt(a))
}
