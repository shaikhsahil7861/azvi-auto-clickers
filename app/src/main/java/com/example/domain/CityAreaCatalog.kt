package com.example.domain

object CityAreaCatalog {
    val bundledCities: List<String> = listOf(
        "Latur",
        "Greater Noida",
        "Noida",
        "Mumbai",
        "Pune",
        "Bengaluru",
        "Hyderabad",
        "Delhi",
        "Chennai",
        "Kolkata",
        "Nagpur",
        "Nashik",
        "Chhatrapati Sambhajinagar",
        "Kolhapur",
        "Solapur"
    )

    private val areasByCity: Map<String, List<String>> = mapOf(
        // 12 areas
        "Latur" to listOf(
            "Gandhi Chowk", "MIDC Latur", "Ausa Road", "Barshi Road", "Shivaji Chowk",
            "Ganjgolai", "Ambajogai Road", "Raje Shivaji Nagar", "Vikas Nagar",
            "Railway Station", "Kava Road", "Subhash Chowk"
        ),
        // 14 areas
        "Greater Noida" to listOf(
            "Pari Chowk", "Knowledge Park II", "Knowledge Park III", "Alpha I",
            "Alpha II", "Beta I", "Beta II", "Gamma I", "Gamma II",
            "Delta I", "Techzone IV", "Gaur City", "Surajpur", "Kasna"
        ),
        // 12 areas
        "Noida" to listOf(
            "Sector 18", "Sector 62", "Sector 63", "Sector 15", "Sector 16",
            "Botanical Garden", "City Centre", "Sector 52", "Sector 76",
            "Sector 137", "Film City", "Atta Market"
        ),
        // 12 areas
        "Mumbai" to listOf(
            "Andheri West", "Andheri East", "Bandra West", "Dadar", "Kurla",
            "Powai", "Borivali", "Malad", "Thane West", "Lower Parel",
            "Goregaon", "CSMT"
        ),
        // 12 areas
        "Pune" to listOf(
            "Hinjewadi", "Kothrud", "Wakad", "Viman Nagar", "Kharadi",
            "Shivajinagar", "Baner", "Hadapsar", "Swargate", "Magarpatta",
            "Pimpri", "Aundh"
        ),
        // 12 areas
        "Bengaluru" to listOf(
            "Koramangala", "Indiranagar", "Whitefield", "Electronic City", "HSR Layout",
            "BTM Layout", "Marathahalli", "Jayanagar", "MG Road", "Hebbal",
            "Yeshwanthpur", "Yelahanka"
        ),
        // 12 areas
        "Hyderabad" to listOf(
            "HITEC City", "Gachibowli", "Madhapur", "Kukatpally", "Banjara Hills",
            "Jubilee Hills", "Secunderabad", "Ameerpet", "LB Nagar", "Begumpet",
            "Dilsukhnagar", "Kondapur"
        ),
        // 12 areas
        "Delhi" to listOf(
            "Connaught Place", "Karol Bagh", "Saket", "Dwarka", "Rohini",
            "Lajpat Nagar", "Rajouri Garden", "Hauz Khas", "Pitampura",
            "Nehru Place", "Kashmere Gate", "Janakpuri"
        ),
        // 12 areas
        "Chennai" to listOf(
            "T. Nagar", "Anna Nagar", "Adyar", "Velachery", "OMR",
            "Guindy", "Tambaram", "Nungambakkam", "Porur", "Mylapore",
            "Egmore", "Perambur"
        ),
        // 12 areas
        "Kolkata" to listOf(
            "Salt Lake", "New Town", "Park Street", "Howrah", "Gariahat",
            "Ballygunge", "Esplanade", "Sealdah", "Tollygunge", "Dum Dum",
            "Behala", "Jadavpur"
        ),
        // 12 areas
        "Nagpur" to listOf(
            "Sitabuldi", "Dharampeth", "MIHAN", "Sadar", "Manish Nagar",
            "Wardha Road", "Civil Lines", "Hingna", "Kamptee Road",
            "Trimurti Nagar", "Pratap Nagar", "Itwari"
        ),
        // 10 areas
        "Nashik" to listOf(
            "College Road", "Gangapur Road", "CIDCO", "Panchavati", "Nashik Road",
            "Satpur MIDC", "Ambad MIDC", "Indira Nagar", "Dwarka Circle", "CBS"
        ),
        // 10 areas
        "Chhatrapati Sambhajinagar" to listOf(
            "Cidco N-1", "Kranti Chowk", "Jalna Road", "Waluj MIDC", "Usmanpura",
            "Garkheda", "Aurangpura", "Station Road", "Chikalthana", "Paithan Gate"
        ),
        // 10 areas
        "Kolhapur" to listOf(
            "Rajarampuri", "Shahupuri", "Tarabai Park", "Rankala", "Shiroli MIDC",
            "Ruikar Colony", "Kalamba", "Mahadwar Road", "CBS Kolhapur", "Nagala Park"
        ),
        // 10 areas
        "Solapur" to listOf(
            "Saat Rasta", "Hotgi Road", "Akkalkot Road", "Vijapur Road", "Jule Solapur",
            "Navi Peth", "Railway Lines", "Bale", "Murarji Peth", "MIDC Chincholi"
        )
    )

    fun isBundledCity(city: String): Boolean =
        bundledCities.any { it.equals(city.trim(), ignoreCase = true) }

    fun getTopAreasForCity(city: String): List<String> {
        val trimmed = city.trim()
        val matchedKey = bundledCities.firstOrNull { it.equals(trimmed, ignoreCase = true) }
            ?: return emptyList()
        return areasByCity[matchedKey].orEmpty()
    }
}
