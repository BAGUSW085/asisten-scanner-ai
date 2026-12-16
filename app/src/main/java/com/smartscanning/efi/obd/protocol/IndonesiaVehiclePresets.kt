package com.smartscanning.efi.obd.protocol

import com.smartscanning.efi.core.model.AirSensorType
import com.smartscanning.efi.core.model.O2SensorType
import com.smartscanning.efi.core.model.VehicleProfile

data class IndonesiaVehiclePreset(
    val id: String,
    val brand: String,
    val model: String,
    val defaultYear: Int,
    val displacementCc: Int,
    val typicalAirSensor: AirSensorType,
    val typicalO2Sensor: O2SensorType,
    val workshopNote: String
) {
    fun toVehicleProfile(year: Int = defaultYear, transmission: String = "Manual"): VehicleProfile =
        VehicleProfile(
            brand = brand,
            model = model,
            year = year,
            displacementCc = displacementCc,
            transmission = transmission,
            airSensorType = typicalAirSensor,
            o2SensorType = typicalO2Sensor,
            presetId = id
        )
}

/**
 * FR-04: Preset mobil bensin populer Indonesia untuk kalkulasi VE% otomatis & referensi sensor khas.
 */
object IndonesiaVehiclePresets {

    val all: List<IndonesiaVehiclePreset> = listOf(
        IndonesiaVehiclePreset(
            id = "toyota_avanza_15",
            brand = "Toyota",
            model = "Avanza / Veloz 1.5 (2NR-VE)",
            defaultYear = 2019,
            displacementCc = 1496,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Dual VVT-i; cek kebersihan throttle body & OCV bila idle tidak stabil."
        ),
        IndonesiaVehiclePreset(
            id = "toyota_avanza_13",
            brand = "Toyota",
            model = "Avanza 1.3 (1NR-VE / K3-VE)",
            defaultYear = 2016,
            displacementCc = 1329,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Umumnya memakai sensor MAP; model <2012 sebagian memakai KWP/M-OBD."
        ),
        IndonesiaVehiclePreset(
            id = "toyota_innova_20",
            brand = "Toyota",
            model = "Kijang Innova 2.0 Bensin (1TR-FE)",
            defaultYear = 2017,
            displacementCc = 1998,
            typicalAirSensor = AirSensorType.MAF,
            typicalO2Sensor = O2SensorType.WIDEBAND_AF_TOYOTA,
            workshopNote = "Memakai MAF & A/F Sensor Wideband (~3,3 V stoikiometri). Cek MAF & koil bila brebet."
        ),
        IndonesiaVehiclePreset(
            id = "toyota_rush_15",
            brand = "Toyota",
            model = "Rush 1.5 (2NR-VE)",
            defaultYear = 2020,
            displacementCc = 1496,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Sering dijumpai kerak throttle body & busi aus pada KM 40rb+."
        ),
        IndonesiaVehiclePreset(
            id = "toyota_calya_12",
            brand = "Toyota",
            model = "Calya / Agya 1.2 (3NR-VE)",
            defaultYear = 2020,
            displacementCc = 1197,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Mesin 4 silinder MAP; peka terhadap kualitas oktan BBM (knock/timing mundur)."
        ),
        IndonesiaVehiclePreset(
            id = "toyota_yaris_15",
            brand = "Toyota",
            model = "Yaris / Vios 1.5 (1NZ / 2NR)",
            defaultYear = 2016,
            displacementCc = 1497,
            typicalAirSensor = AirSensorType.MAF,
            typicalO2Sensor = O2SensorType.WIDEBAND_AF_TOYOTA,
            workshopNote = "Varian 1NZ memakai MAF + Wideband A/F Sensor (~3,3 V)."
        ),
        IndonesiaVehiclePreset(
            id = "daihatsu_xenia_13",
            brand = "Daihatsu",
            model = "Xenia / Terios 1.3–1.5",
            defaultYear = 2018,
            displacementCc = 1329,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Berbagi platform mesin NR-VE/3SZ-VE; cek selang vakum & ISC/TB."
        ),
        IndonesiaVehiclePreset(
            id = "daihatsu_sigra_12",
            brand = "Daihatsu",
            model = "Sigra / Ayla 1.2 (3NR-VE)",
            defaultYear = 2021,
            displacementCc = 1197,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Cek tegangan aki & busi iridium/nikel jika mesin pincang saat AC menyala."
        ),
        IndonesiaVehiclePreset(
            id = "daihatsu_granmax_15",
            brand = "Daihatsu",
            model = "Gran Max / Luxio 1.5 (3SZ-VE)",
            defaultYear = 2018,
            displacementCc = 1495,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Kendaraan niaga; sering mengalami suhu ruang mesin tinggi & soket koil getas."
        ),
        IndonesiaVehiclePreset(
            id = "honda_brio_12",
            brand = "Honda",
            model = "Brio 1.2 (L12B i-VTEC)",
            defaultYear = 2020,
            displacementCc = 1199,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.WIDEBAND_AF_TOYOTA,
            workshopNote = "Memakai MAP + LAF Wideband; rawan kotor di throttle body & kebocoran intake."
        ),
        IndonesiaVehiclePreset(
            id = "honda_mobilio_15",
            brand = "Honda",
            model = "Mobilio / BR-V / Jazz / HR-V 1.5 (L15Z)",
            defaultYear = 2018,
            displacementCc = 1496,
            typicalAirSensor = AirSensorType.MAF,
            typicalO2Sensor = O2SensorType.WIDEBAND_AF_TOYOTA,
            workshopNote = "Memakai MAF + MAP sekaligus; sangat akurat untuk kalkulasi Efisiensi Volumetrik (VE%)."
        ),
        IndonesiaVehiclePreset(
            id = "mitsubishi_xpander_15",
            brand = "Mitsubishi",
            model = "Xpander 1.5 (4A91 MIVEC)",
            defaultYear = 2020,
            displacementCc = 1499,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Cek tekanan pompa BBM (recall fuel pump pada unit awal) bila Lean di 2500 RPM."
        ),
        IndonesiaVehiclePreset(
            id = "suzuki_ertiga_15",
            brand = "Suzuki",
            model = "Ertiga / XL7 1.5 (K15B)",
            defaultYear = 2020,
            displacementCc = 1462,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Cek koil & celah busi serta kebersihan filter udara jika tenaga loyo."
        ),
        IndonesiaVehiclePreset(
            id = "suzuki_carry_15",
            brand = "Suzuki",
            model = "New Carry 1.5 (K15B-C)",
            defaultYear = 2021,
            displacementCc = 1462,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Armada niaga; perhatikan suhu ECT, filter bensin, dan tegangan pengisian."
        ),
        IndonesiaVehiclePreset(
            id = "nissan_livina_15",
            brand = "Nissan",
            model = "Grand Livina 1.5 (HR15DE)",
            defaultYear = 2015,
            displacementCc = 1498,
            typicalAirSensor = AirSensorType.MAF,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "Memakai MAF; sangat responsif terhadap pembersihan MAF & relearn pedal/TB."
        ),
        IndonesiaVehiclePreset(
            id = "wuling_confero_15",
            brand = "Wuling",
            model = "Confero / Cortez 1.5",
            defaultYear = 2019,
            displacementCc = 1485,
            typicalAirSensor = AirSensorType.MAP,
            typicalO2Sensor = O2SensorType.NARROWBAND,
            workshopNote = "OBD-II CAN standar; cek celah busi dan kualitas BBM bila muncul misfire."
        )
    )

    fun findById(id: String?): IndonesiaVehiclePreset? = all.firstOrNull { it.id == id }
}
