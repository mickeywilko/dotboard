package uk.livetrains.auto.data.darwin

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Raw LDBWS (Darwin) JSON shapes, as returned by the Rail Data Marketplace
 * GetDepartureBoard / GetServiceDetails endpoints (api version 20220120).
 * Only the fields we use are declared; everything is nullable or defaulted
 * because Darwin omits fields freely (e.g. no "platform" when unknown).
 * Internal to the darwin package: never exposed past DarwinMapper.
 */

@Serializable
internal data class BoardDto(
    val locationName: String? = null,
    val crs: String? = null,
    val nrccMessages: List<NrccMessageDto>? = null,
    val trainServices: List<ServiceItemDto>? = null,
)

@Serializable
internal data class NrccMessageDto(
    @SerialName("Value") val value: String? = null,
)

@Serializable
internal data class ServiceItemDto(
    val serviceID: String? = null,
    val std: String? = null,
    val etd: String? = null,
    val platform: String? = null,
    val operator: String? = null,
    val destination: List<LocationDto>? = null,
    val isCancelled: Boolean = false,
    val cancelReason: String? = null,
    val delayReason: String? = null,
)

@Serializable
internal data class LocationDto(
    val locationName: String? = null,
    val crs: String? = null,
    val via: String? = null,
)

@Serializable
internal data class ServiceDetailsDto(
    val locationName: String? = null,
    val crs: String? = null,
    val operator: String? = null,
    val platform: String? = null,
    val std: String? = null,
    val etd: String? = null,
    val atd: String? = null,
    val isCancelled: Boolean = false,
    val cancelReason: String? = null,
    val delayReason: String? = null,
    val previousCallingPoints: List<CallingPointListDto>? = null,
    val subsequentCallingPoints: List<CallingPointListDto>? = null,
)

@Serializable
internal data class CallingPointListDto(
    val callingPoint: List<CallingPointDto>? = null,
)

@Serializable
internal data class CallingPointDto(
    val locationName: String? = null,
    val crs: String? = null,
    val st: String? = null,
    val et: String? = null,
    val at: String? = null,
    val isCancelled: Boolean = false,
)
