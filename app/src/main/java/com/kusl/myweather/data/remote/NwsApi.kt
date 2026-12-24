package com.kusl.myweather.data.remote

import com.kusl.myweather.data.remote.dto.AlertsResponseDto
import com.kusl.myweather.data.remote.dto.ForecastResponseDto
import com.kusl.myweather.data.remote.dto.ObservationResponseDto
import com.kusl.myweather.data.remote.dto.PointResponseDto
import com.kusl.myweather.data.remote.dto.StationsResponseDto
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query

interface NwsApi {

    @GET("points/{point}")
    suspend fun getPoint(
        @Path(value = "point", encoded = true) point: String,
    ): Response<PointResponseDto>

    @GET("gridpoints/{office}/{coords}/forecast")
    suspend fun getForecast(
        @Path("office") office: String,
        @Path(value = "coords", encoded = true) coords: String,
        @Header("If-None-Match") ifNoneMatch: String? = null,
        @Header(HttpCacheInterceptor.REFRESH_HEADER) refresh: String? = null,
    ): Response<ForecastResponseDto>

    @GET("alerts/active")
    suspend fun getActiveAlerts(
        @Query(value = "point", encoded = true) point: String,
        @Header(HttpCacheInterceptor.REFRESH_HEADER) refresh: String? = null,
    ): Response<AlertsResponseDto>

    @GET("gridpoints/{office}/{coords}/forecast/hourly")
    suspend fun getForecastHourly(
        @Path("office") office: String,
        @Path(value = "coords", encoded = true) coords: String,
        @Header(HttpCacheInterceptor.REFRESH_HEADER) refresh: String? = null,
    ): Response<ForecastResponseDto>

    @GET("gridpoints/{office}/{coords}/stations")
    suspend fun getObservationStations(
        @Path("office") office: String,
        @Path(value = "coords", encoded = true) coords: String,
    ): Response<StationsResponseDto>

    @GET("stations/{stationId}/observations/latest")
    suspend fun getLatestObservation(
        @Path(value = "stationId", encoded = true) stationId: String,
        @Header(HttpCacheInterceptor.REFRESH_HEADER) refresh: String? = null,
    ): Response<ObservationResponseDto>
}
