package com.simplehrm.local.ui.screens

internal object VehicleCatalog {
    val brands: List<String> = listOf(
        "Toyota", "Hyundai", "Nissan", "Ford", "Mitsubishi",
        "Isuzu", "Kia", "Honda", "Mahindra", "Tata",
        "Suzuki", "Chevrolet", "GMC", "Mazda", "MG", "Other"
    )

    val modelsByBrand: Map<String, List<String>> = mapOf(
        "Toyota" to listOf("Hilux", "Land Cruiser", "Prado", "Fortuner", "Camry", "Corolla", "Yaris", "Hiace", "Innova", "RAV4", "Coaster", "Other"),
        "Hyundai" to listOf("Accent", "Elantra", "Sonata", "Tucson", "Santa Fe", "Creta", "Staria", "H-1", "Kona", "Palisade", "Other"),
        "Nissan" to listOf("Sunny", "Altima", "Patrol", "Navara", "X-Trail", "Kicks", "Urvan", "Pathfinder", "Other"),
        "Ford" to listOf("Ranger", "F-150", "Explorer", "Expedition", "Taurus", "Territory", "Transit", "Other"),
        "Mitsubishi" to listOf("L200", "Pajero", "Outlander", "ASX", "Attrage", "Montero Sport", "Canter", "Other"),
        "Isuzu" to listOf("D-Max", "MU-X", "NPR", "NKR", "NQR", "Other"),
        "Kia" to listOf("Pegas", "Cerato", "K5", "Sportage", "Sorento", "Seltos", "Carnival", "Bongo", "Other"),
        "Honda" to listOf("City", "Civic", "Accord", "CR-V", "HR-V", "Pilot", "Other"),
        "Mahindra" to listOf("Bolero", "Pik-Up", "Scorpio", "Thar", "XUV700", "XUV 3XO", "Marazzo", "Other"),
        "Tata" to listOf("Ace", "Xenon", "Yodha", "Nexon", "Harrier", "Safari", "Other"),
        "Suzuki" to listOf("Swift", "Dzire", "Ertiga", "Jimny", "Vitara", "Ciaz", "Carry", "Other"),
        "Chevrolet" to listOf("Silverado", "Tahoe", "Suburban", "Captiva", "Malibu", "Colorado", "Other"),
        "GMC" to listOf("Sierra", "Yukon", "Terrain", "Acadia", "Other"),
        "Mazda" to listOf("Mazda 3", "Mazda 6", "CX-5", "CX-9", "BT-50", "Other"),
        "MG" to listOf("MG5", "MG6", "ZS", "HS", "RX5", "T60", "Other"),
        "Other" to listOf("Other")
    )

    data class ParsedVehicle(val brand: String, val model: String, val customBrand: String, val customModel: String)

    fun parseExisting(vehicleName: String?): ParsedVehicle {
        val raw = vehicleName?.trim().orEmpty()
        if (raw.isEmpty()) return ParsedVehicle("Toyota", "Hilux", "", "")
        val matchedBrand = brands.filter { it != "Other" }.firstOrNull { b ->
            raw.equals(b, ignoreCase = true) || raw.startsWith("$b ", ignoreCase = true)
        } ?: return ParsedVehicle("Other", "Other", raw, "")
        val rest = raw.drop(matchedBrand.length).trim()
        val list = modelsByBrand[matchedBrand].orEmpty()
        if (rest.isEmpty()) return ParsedVehicle(matchedBrand, list.firstOrNull() ?: "Other", "", "")
        val matchedModel = list.filter { it != "Other" }.firstOrNull { m -> rest.equals(m, ignoreCase = true) }
        return if (matchedModel != null) ParsedVehicle(matchedBrand, matchedModel, "", "")
        else ParsedVehicle(matchedBrand, "Other", "", rest)
    }
}
