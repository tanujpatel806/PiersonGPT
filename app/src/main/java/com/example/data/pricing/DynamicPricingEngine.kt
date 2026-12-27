package com.example.data.pricing

import android.util.Log
import com.example.data.model.SubscriptionTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

enum class BillingCycle(
    val label: String,
    val discountMultiplier: Double,
    val periodSuffix: String,
    val badge: String?
) {
    MONTHLY("Monthly", 1.0, "/ month", null),
    ANNUAL("Annual", 0.83, "/ mo · billed yearly", "Save 17%")
}

data class CountryEconomicProfile(
    val countryCode: String,
    val countryName: String,
    val flagEmoji: String,
    val currencyCode: String,
    val currencySymbol: String,
    val fallbackRatePerInr: Double,
    val pppIndexMultiplier: Double,
    val inflationMacroAdjustment: Double,
    val govtTaxRatePercent: Double,
    val govtTaxPolicyLabel: String,
    val economicTierNote: String
)

data class DynamicTierQuote(
    val tier: SubscriptionTier,
    val country: CountryEconomicProfile,
    val billingCycle: BillingCycle,
    val liveFxRateUsed: Double,
    val fxSourceLive: Boolean,
    val baseConvertedAmount: Double,
    val pppAdjustedAmount: Double,
    val macroAdjustedAmount: Double,
    val govtTaxAmount: Double,
    val finalLocalPrice: Double,
    val annualTotalLocalPrice: Double,
    val formattedPrice: String,
    val formattedAnnualTotal: String,
    val effectiveInrEquivalent: Double
)

object DynamicPricingEngine {
    private const val TAG = "DynamicPricing"
    private const val LIVE_FX_ENDPOINT = "https://open.er-api.com/v6/latest/INR"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var cachedRates: Map<String, Double> = emptyMap()

    @Volatile
    private var lastFetchTimeMs: Long = 0L

    @Volatile
    var lastUpdatedTimestampLabel: String = "Macro baseline"
        private set

    val supportedCountries: List<CountryEconomicProfile> = listOf(
        CountryEconomicProfile(
            countryCode = "IN",
            countryName = "India",
            flagEmoji = "🇮🇳",
            currencyCode = "INR",
            currencySymbol = "₹",
            fallbackRatePerInr = 1.0,
            pppIndexMultiplier = 1.0,
            inflationMacroAdjustment = 1.0,
            govtTaxRatePercent = 18.0,
            govtTaxPolicyLabel = "18% IGST (OIDAR Digital Services)",
            economicTierNote = "Base INR Home Market · Exact ₹99 / ₹399 / ₹10,000 base"
        ),
        CountryEconomicProfile(
            countryCode = "US",
            countryName = "United States",
            flagEmoji = "🇺🇸",
            currencyCode = "USD",
            currencySymbol = "$",
            fallbackRatePerInr = 0.0118,
            pppIndexMultiplier = 2.45,
            inflationMacroAdjustment = 1.03,
            govtTaxRatePercent = 0.0,
            govtTaxPolicyLabel = "0% Federal Digital Tax (State-Exempt Base)",
            economicTierNote = "High-GDP PPP Tier · CPI +3% Macro Index"
        ),
        CountryEconomicProfile(
            countryCode = "GB",
            countryName = "United Kingdom",
            flagEmoji = "🇬🇧",
            currencyCode = "GBP",
            currencySymbol = "£",
            fallbackRatePerInr = 0.0092,
            pppIndexMultiplier = 2.25,
            inflationMacroAdjustment = 1.04,
            govtTaxRatePercent = 20.0,
            govtTaxPolicyLabel = "20% UK Digital Services VAT",
            economicTierNote = "High-Income PPP Tier · BoE Inflation Index"
        ),
        CountryEconomicProfile(
            countryCode = "DE",
            countryName = "Germany (EU)",
            flagEmoji = "🇩🇪",
            currencyCode = "EUR",
            currencySymbol = "€",
            fallbackRatePerInr = 0.0109,
            pppIndexMultiplier = 2.15,
            inflationMacroAdjustment = 1.025,
            govtTaxRatePercent = 19.0,
            govtTaxPolicyLabel = "19% EU MwSt Digital VAT",
            economicTierNote = "Eurozone PPP Tier · ECB HICP Index"
        ),
        CountryEconomicProfile(
            countryCode = "FR",
            countryName = "France (EU)",
            flagEmoji = "🇫🇷",
            currencyCode = "EUR",
            currencySymbol = "€",
            fallbackRatePerInr = 0.0109,
            pppIndexMultiplier = 2.10,
            inflationMacroAdjustment = 1.025,
            govtTaxRatePercent = 20.0,
            govtTaxPolicyLabel = "20% EU TVA + Digital Levy",
            economicTierNote = "Eurozone PPP Tier · Digital Services Regime"
        ),
        CountryEconomicProfile(
            countryCode = "SG",
            countryName = "Singapore",
            flagEmoji = "🇸🇬",
            currencyCode = "SGD",
            currencySymbol = "S$",
            fallbackRatePerInr = 0.0158,
            pppIndexMultiplier = 2.20,
            inflationMacroAdjustment = 1.02,
            govtTaxRatePercent = 9.0,
            govtTaxPolicyLabel = "9% IRAS Overseas Vendor GST",
            economicTierNote = "APAC Financial Hub PPP Tier"
        ),
        CountryEconomicProfile(
            countryCode = "AE",
            countryName = "United Arab Emirates",
            flagEmoji = "🇦🇪",
            currencyCode = "AED",
            currencySymbol = "د.إ",
            fallbackRatePerInr = 0.0433,
            pppIndexMultiplier = 1.95,
            inflationMacroAdjustment = 1.015,
            govtTaxRatePercent = 5.0,
            govtTaxPolicyLabel = "5% FTA Electronic Services VAT",
            economicTierNote = "GCC Low-Tax Digital Corridor"
        ),
        CountryEconomicProfile(
            countryCode = "JP",
            countryName = "Japan",
            flagEmoji = "🇯🇵",
            currencyCode = "JPY",
            currencySymbol = "¥",
            fallbackRatePerInr = 1.80,
            pppIndexMultiplier = 1.85,
            inflationMacroAdjustment = 1.02,
            govtTaxRatePercent = 10.0,
            govtTaxPolicyLabel = "10% NTA Consumption Tax (JCT)",
            economicTierNote = "East Asia PPP Tier · FX Stabilized"
        ),
        CountryEconomicProfile(
            countryCode = "KR",
            countryName = "South Korea",
            flagEmoji = "🇰🇷",
            currencyCode = "KRW",
            currencySymbol = "₩",
            fallbackRatePerInr = 16.4,
            pppIndexMultiplier = 1.80,
            inflationMacroAdjustment = 1.02,
            govtTaxRatePercent = 10.0,
            govtTaxPolicyLabel = "10% NTS Electronic Services VAT",
            economicTierNote = "East Asia Innovation Economy PPP Tier"
        ),
        CountryEconomicProfile(
            countryCode = "AU",
            countryName = "Australia",
            flagEmoji = "🇦🇺",
            currencyCode = "AUD",
            currencySymbol = "A$",
            fallbackRatePerInr = 0.0181,
            pppIndexMultiplier = 2.25,
            inflationMacroAdjustment = 1.035,
            govtTaxRatePercent = 10.0,
            govtTaxPolicyLabel = "10% ATO Imported Services GST",
            economicTierNote = "Oceania PPP Tier · RBA Macro Factor"
        ),
        CountryEconomicProfile(
            countryCode = "CA",
            countryName = "Canada",
            flagEmoji = "🇨🇦",
            currencyCode = "CAD",
            currencySymbol = "C$",
            fallbackRatePerInr = 0.0165,
            pppIndexMultiplier = 2.15,
            inflationMacroAdjustment = 1.025,
            govtTaxRatePercent = 5.0,
            govtTaxPolicyLabel = "5% CRA Federal Digital GST",
            economicTierNote = "North America PPP Tier"
        ),
        CountryEconomicProfile(
            countryCode = "BR",
            countryName = "Brazil",
            flagEmoji = "🇧🇷",
            currencyCode = "BRL",
            currencySymbol = "R$",
            fallbackRatePerInr = 0.068,
            pppIndexMultiplier = 1.15,
            inflationMacroAdjustment = 1.045,
            govtTaxRatePercent = 12.0,
            govtTaxPolicyLabel = "12% ISS / PIS-COFINS Digital Tax",
            economicTierNote = "LATAM Emerging Economy PPP Adjustment"
        ),
        CountryEconomicProfile(
            countryCode = "MX",
            countryName = "Mexico",
            flagEmoji = "🇲🇽",
            currencyCode = "MXN",
            currencySymbol = "MX$",
            fallbackRatePerInr = 0.238,
            pppIndexMultiplier = 1.25,
            inflationMacroAdjustment = 1.04,
            govtTaxRatePercent = 16.0,
            govtTaxPolicyLabel = "16% SAT Digital Services IVA",
            economicTierNote = "LATAM Nearshore PPP Adjustment"
        ),
        CountryEconomicProfile(
            countryCode = "ID",
            countryName = "Indonesia",
            flagEmoji = "🇮🇩",
            currencyCode = "IDR",
            currencySymbol = "Rp",
            fallbackRatePerInr = 188.0,
            pppIndexMultiplier = 0.92,
            inflationMacroAdjustment = 1.025,
            govtTaxRatePercent = 11.0,
            govtTaxPolicyLabel = "11% PMSE Digital PPN VAT",
            economicTierNote = "ASEAN Growth Economy Discounted PPP"
        ),
        CountryEconomicProfile(
            countryCode = "PH",
            countryName = "Philippines",
            flagEmoji = "🇵🇭",
            currencyCode = "PHP",
            currencySymbol = "₱",
            fallbackRatePerInr = 0.69,
            pppIndexMultiplier = 0.95,
            inflationMacroAdjustment = 1.03,
            govtTaxRatePercent = 12.0,
            govtTaxPolicyLabel = "12% BIR Digital Services VAT",
            economicTierNote = "Southeast Asia Value PPP Tier"
        ),
        CountryEconomicProfile(
            countryCode = "NG",
            countryName = "Nigeria",
            flagEmoji = "🇳🇬",
            currencyCode = "NGN",
            currencySymbol = "₦",
            fallbackRatePerInr = 18.9,
            pppIndexMultiplier = 0.72,
            inflationMacroAdjustment = 1.08,
            govtTaxRatePercent = 7.5,
            govtTaxPolicyLabel = "7.5% FIRS Digital Services VAT",
            economicTierNote = "Emerging Market PPP Relief + FX Volatility Buffer"
        ),
        CountryEconomicProfile(
            countryCode = "ZA",
            countryName = "South Africa",
            flagEmoji = "🇿🇦",
            currencyCode = "ZAR",
            currencySymbol = "R",
            fallbackRatePerInr = 0.215,
            pppIndexMultiplier = 1.10,
            inflationMacroAdjustment = 1.045,
            govtTaxRatePercent = 15.0,
            govtTaxPolicyLabel = "15% SARS Electronic Services VAT",
            economicTierNote = "Sub-Saharan Regional Economy PPP Tier"
        ),
        CountryEconomicProfile(
            countryCode = "CH",
            countryName = "Switzerland",
            flagEmoji = "🇨🇭",
            currencyCode = "CHF",
            currencySymbol = "CHF ",
            fallbackRatePerInr = 0.0104,
            pppIndexMultiplier = 2.70,
            inflationMacroAdjustment = 1.01,
            govtTaxRatePercent = 8.1,
            govtTaxPolicyLabel = "8.1% ESTV Swiss Digital VAT",
            economicTierNote = "Ultra-High PPP Tier · Low Inflation Corridor"
        )
    )

    fun countryForCode(code: String?): CountryEconomicProfile {
        val normalized = code?.uppercase(Locale.US)?.trim()
        return supportedCountries.firstOrNull { it.countryCode == normalized }
            ?: supportedCountries.first()
    }

    fun detectDeviceCountryCode(): String {
        val detected = Locale.getDefault().country.uppercase(Locale.US)
        return if (supportedCountries.any { it.countryCode == detected }) detected else "IN"
    }

    suspend fun refreshLiveFxRates(forceRefresh: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedRates.isNotEmpty() && now - lastFetchTimeMs < 30 * 60 * 1000L) {
            return@withContext true
        }
        try {
            val request = Request.Builder()
                .url(LIVE_FX_ENDPOINT)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext false
                val body = resp.body?.string().orEmpty()
                val json = JSONObject(body)
                val ratesObj = json.optJSONObject("rates") ?: return@withContext false
                val parsed = mutableMapOf<String, Double>()
                val keys = ratesObj.keys()
                while (keys.hasNext()) {
                    val currency = keys.next()
                    val rate = ratesObj.optDouble(currency, Double.NaN)
                    if (!rate.isNaN() && rate > 0.0) {
                        parsed[currency] = rate
                    }
                }
                if (parsed.isNotEmpty()) {
                    cachedRates = parsed
                    lastFetchTimeMs = now
                    val timeLabel = SimpleDateFormat("HH:mm", Locale.US).format(Date(now))
                    lastUpdatedTimestampLabel = "Live FX · updated $timeLabel"
                    return@withContext true
                }
            }
            false
        } catch (e: Exception) {
            Log.w(TAG, "Live FX fetch unavailable, using offline macro baseline: ${e.message}")
            false
        }
    }

    fun calculateQuote(
        tier: SubscriptionTier,
        country: CountryEconomicProfile,
        includeGovtTax: Boolean = true,
        billingCycle: BillingCycle = BillingCycle.MONTHLY
    ): DynamicTierQuote {
        val liveRate = cachedRates[country.currencyCode]
        val fxUsed = liveRate ?: country.fallbackRatePerInr
        val isLive = liveRate != null

        if (tier.basePriceInr <= 0.0) {
            return DynamicTierQuote(
                tier = tier,
                country = country,
                billingCycle = billingCycle,
                liveFxRateUsed = fxUsed,
                fxSourceLive = isLive,
                baseConvertedAmount = 0.0,
                pppAdjustedAmount = 0.0,
                macroAdjustedAmount = 0.0,
                govtTaxAmount = 0.0,
                finalLocalPrice = 0.0,
                annualTotalLocalPrice = 0.0,
                formattedPrice = "${country.currencySymbol}0",
                formattedAnnualTotal = "${country.currencySymbol}0",
                effectiveInrEquivalent = 0.0
            )
        }

        val discountedBaseInr = tier.basePriceInr * billingCycle.discountMultiplier
        val baseConverted = discountedBaseInr * fxUsed
        val pppAdjusted = baseConverted * country.pppIndexMultiplier
        val macroAdjusted = pppAdjusted * country.inflationMacroAdjustment
        val taxAmount = if (includeGovtTax) macroAdjusted * (country.govtTaxRatePercent / 100.0) else 0.0
        val finalMonthlyPrice = if (country.countryCode == "IN" && !includeGovtTax) {
            discountedBaseInr
        } else {
            macroAdjusted + taxAmount
        }
        val annualTotal = finalMonthlyPrice * 12.0
        val inrEquivalent = if (fxUsed > 0.0) finalMonthlyPrice / fxUsed else discountedBaseInr

        return DynamicTierQuote(
            tier = tier,
            country = country,
            billingCycle = billingCycle,
            liveFxRateUsed = fxUsed,
            fxSourceLive = isLive,
            baseConvertedAmount = baseConverted,
            pppAdjustedAmount = pppAdjusted,
            macroAdjustedAmount = macroAdjusted,
            govtTaxAmount = taxAmount,
            finalLocalPrice = finalMonthlyPrice,
            annualTotalLocalPrice = annualTotal,
            formattedPrice = formatCurrency(finalMonthlyPrice, country),
            formattedAnnualTotal = formatCurrency(annualTotal, country),
            effectiveInrEquivalent = inrEquivalent
        )
    }

    fun formatCurrency(amount: Double, country: CountryEconomicProfile): String {
        return when (country.currencyCode) {
            "JPY", "KRW", "IDR", "NGN", "INR" -> {
                val formatter = NumberFormat.getIntegerInstance(Locale.US)
                "${country.currencySymbol}${formatter.format(amount.roundToInt())}"
            }
            else -> {
                val formatted = String.format(Locale.US, "%,.2f", amount)
                "${country.currencySymbol}$formatted"
            }
        }
    }
}
