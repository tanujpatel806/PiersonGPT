package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CreditCost
import com.example.data.model.SubscriptionTier
import com.example.data.pricing.BillingCycle
import com.example.data.pricing.DynamicPricingEngine
import com.example.data.pricing.DynamicTierQuote
import com.example.ui.DataUiState
import com.example.ui.PiersonViewModel
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.CobaltElectric
import com.example.ui.theme.EmeraldVerified
import com.example.ui.theme.ObsidianVoid
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlansScreen(
    viewModel: PiersonViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val selectedCountry by viewModel.selectedCountry.collectAsStateWithLifecycle()
    val detectedLocation by viewModel.detectedLocation.collectAsStateWithLifecycle()
    val isDetectingLocation by viewModel.isDetectingLocation.collectAsStateWithLifecycle()
    val billingCycle by viewModel.billingCycle.collectAsStateWithLifecycle()
    val liveFxLoaded by viewModel.liveFxLoaded.collectAsStateWithLifecycle()
    val fxTimestampLabel by viewModel.fxTimestampLabel.collectAsStateWithLifecycle()
    val includeGovtTax by viewModel.includeGovtTax.collectAsStateWithLifecycle()

    val profile = (profileState as? DataUiState.Success)?.data
    val currentTier = profile?.tier ?: SubscriptionTier.FREE
    val creditsBalance = profile?.creditsBalance ?: 0L

    var pendingSwitchQuote by remember { mutableStateOf<DynamicTierQuote?>(null) }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.detectUserLocation(context = context, preferDeviceLocation = granted)
    }

    val currentTierQuote = remember(currentTier, selectedCountry, includeGovtTax, billingCycle, liveFxLoaded) {
        DynamicPricingEngine.calculateQuote(currentTier, selectedCountry, includeGovtTax, billingCycle)
    }

    val tierOrder = listOf(
        SubscriptionTier.GO,
        SubscriptionTier.PRO,
        SubscriptionTier.BUSINESS,
        SubscriptionTier.FREE
    )

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier.fillMaxSize()
    ) {
        // 1. Active Subscription Management Dashboard
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.5.dp, ChampagneGold.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("active_subscription_card")
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                tint = ChampagneGold,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "ACTIVE SUBSCRIPTION",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ChampagneGold
                                )
                                Text(
                                    text = currentTier.displayName,
                                    style = MaterialTheme.typography.headlineSmall
                                )
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = EmeraldVerified.copy(alpha = 0.18f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "💎 $creditsBalance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldVerified
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "${currentTierQuote.formattedPrice}${billingCycle.periodSuffix}",
                                style = MaterialTheme.typography.titleLarge,
                                color = ChampagneGold
                            )
                            Text(
                                text = "${selectedCountry.flagEmoji} ${selectedCountry.countryName} · ${selectedCountry.currencyCode}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Allowance: 💎 ${currentTier.monthlyCredits}/mo",
                            style = MaterialTheme.typography.labelSmall,
                            color = CobaltElectric
                        )
                    }
                }
            }
        }

        // 2. Real-Time Location & Live Currency Conversion Controls
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, CobaltElectric.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Real-Time Location Currency",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = detectedLocation?.displayLabel(selectedCountry.countryName)
                                    ?: "${selectedCountry.flagEmoji} ${selectedCountry.countryName} (${selectedCountry.currencyCode})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.refreshFxRates() },
                            modifier = Modifier.testTag("refresh_fx_button")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh live FX rates", tint = ChampagneGold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    viewModel.detectUserLocation(context, preferDeviceLocation = true)
                                } else {
                                    locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                }
                            },
                            enabled = !isDetectingLocation,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CobaltElectric),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("detect_location_button")
                        ) {
                            if (isDetectingLocation) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = CobaltElectric,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Detecting…", style = MaterialTheme.typography.labelSmall)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MyLocation,
                                    contentDescription = null,
                                    tint = CobaltElectric,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Detect My Location", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = if (liveFxLoaded) EmeraldVerified.copy(alpha = 0.16f) else CobaltElectric.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "● $fxTimestampLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (liveFxLoaded) EmeraldVerified else CobaltElectric,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }

                    // Country quick-override strip (18 countries)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        DynamicPricingEngine.supportedCountries.forEach { country ->
                            val isSelected = country.countryCode == selectedCountry.countryCode
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectCountry(country) },
                                label = {
                                    Text(
                                        text = "${country.flagEmoji} ${country.countryCode} · ${country.currencyCode}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ChampagneGold.copy(alpha = 0.24f),
                                    selectedLabelColor = ChampagneGold
                                ),
                                modifier = Modifier.testTag("country_chip_${country.countryCode}")
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

                    // Economic & Tax Policy Telemetry
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        PolicyMetric("FX Rate", "1₹ = ${String.format(Locale.US, "%.4f", currentTierQuote.liveFxRateUsed)} ${selectedCountry.currencyCode}")
                        PolicyMetric("PPP Index", "${String.format(Locale.US, "%.2f", selectedCountry.pppIndexMultiplier)}×")
                        PolicyMetric("Govt Tax", "${String.format(Locale.US, "%.1f%%", selectedCountry.govtTaxRatePercent)}")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AccountBalance, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = selectedCountry.govtTaxPolicyLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = ChampagneGold
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Include Government Tax (GST/VAT)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = selectedCountry.economicTierNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = includeGovtTax,
                            onCheckedChange = { viewModel.toggleGovtTax(it) },
                            modifier = Modifier.testTag("govt_tax_switch")
                        )
                    }
                }
            }
        }

        // 3. Monthly vs. Annual Billing Cycle Toggle
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BillingCycle.entries.forEach { cycle ->
                        val selected = billingCycle == cycle
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) ChampagneGold else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { viewModel.selectBillingCycle(cycle) }
                                .testTag("billing_cycle_${cycle.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cycle.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ObsidianVoid else MaterialTheme.colorScheme.onSurface
                                )
                                if (cycle.badge != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) ObsidianVoid else EmeraldVerified.copy(alpha = 0.2f)
                                    ) {
                                        Text(
                                            text = cycle.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) ChampagneGold else EmeraldVerified,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Subscription Tier Cards (Go, Pro, Business, Starter)
        items(tierOrder, key = { it.id }) { tier ->
            val quote = remember(tier, selectedCountry, includeGovtTax, billingCycle, liveFxLoaded) {
                DynamicPricingEngine.calculateQuote(tier, selectedCountry, includeGovtTax, billingCycle)
            }
            SubscriptionTierCard(
                quote = quote,
                currentTier = currentTier,
                isRecommended = tier == SubscriptionTier.PRO,
                onSelect = { pendingSwitchQuote = quote }
            )
        }

        // 5. Go vs. Pro vs. Business Quick Comparison Matrix
        item {
            val goQuote = remember(selectedCountry, includeGovtTax, billingCycle, liveFxLoaded) {
                DynamicPricingEngine.calculateQuote(SubscriptionTier.GO, selectedCountry, includeGovtTax, billingCycle)
            }
            val proQuote = remember(selectedCountry, includeGovtTax, billingCycle, liveFxLoaded) {
                DynamicPricingEngine.calculateQuote(SubscriptionTier.PRO, selectedCountry, includeGovtTax, billingCycle)
            }
            val bizQuote = remember(selectedCountry, includeGovtTax, billingCycle, liveFxLoaded) {
                DynamicPricingEngine.calculateQuote(SubscriptionTier.BUSINESS, selectedCountry, includeGovtTax, billingCycle)
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, tint = ChampagneGold, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tier Comparison (${selectedCountry.currencyCode})", style = MaterialTheme.typography.titleSmall)
                    }
                    ComparisonRow("Feature", "Go", "Pro", "Business", isHeader = true)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    ComparisonRow("Base (INR)", "₹99", "₹399", "₹10,000")
                    ComparisonRow("Local Rate", goQuote.formattedPrice, proQuote.formattedPrice, bizQuote.formattedPrice)
                    ComparisonRow("Credits/Mo", "💎 150", "💎 800", "💎 25,000")
                    ComparisonRow("Google Engine", "Unlimited", "Unlimited", "Unlimited")
                    ComparisonRow("Max Decks", "37", "200", "6,250")
                    ComparisonRow("Max PDFs", "30", "160", "5,000")
                }
            }
        }

        // 6. Credit Usage Reference Strip
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("💎", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Credit Usage Schedule", style = MaterialTheme.typography.titleSmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        CreditRateBadge("Google Engine", "Free")
                        CreditRateBadge("PowerPoint", "💎 ${CreditCost.PPTX}")
                        CreditRateBadge("PDF", "💎 ${CreditCost.PDF}")
                    }
                }
            }
        }
    }

    // Plan Switch Confirmation Bottom Sheet
    pendingSwitchQuote?.let { targetQuote ->
        val isUpgrade = targetQuote.tier.basePriceInr > currentTier.basePriceInr
        ModalBottomSheet(
            onDismissRequest = { pendingSwitchQuote = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = ChampagneGold)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isUpgrade) "Confirm Plan Upgrade" else "Confirm Plan Switch",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BreakdownLine("Transition", "${currentTier.displayName} → ${targetQuote.tier.displayName}")
                        BreakdownLine("Region & Currency", "${targetQuote.country.flagEmoji} ${targetQuote.country.countryName} (${targetQuote.country.currencyCode})")
                        BreakdownLine("Billing Cycle", targetQuote.billingCycle.label)
                        BreakdownLine("Localized Price", "${targetQuote.formattedPrice}${targetQuote.billingCycle.periodSuffix}")
                        if (targetQuote.billingCycle == BillingCycle.ANNUAL && targetQuote.tier.basePriceInr > 0) {
                            BreakdownLine("Annual Total", "${targetQuote.formattedAnnualTotal} / year")
                        }
                        BreakdownLine(
                            "Immediate Credit Grant",
                            if (targetQuote.tier == SubscriptionTier.FREE) "💎 0 credits" else "+💎 ${targetQuote.tier.monthlyCredits} credits"
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                ) {
                    OutlinedButton(
                        onClick = { pendingSwitchQuote = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val chosen = targetQuote.tier
                            pendingSwitchQuote = null
                            viewModel.activatePlan(chosen)
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ChampagneGold,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(50.dp)
                            .testTag("confirm_plan_switch_button")
                    ) {
                        Text("Confirm Switch", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicyMetric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CreditRateBadge(label: String, cost: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(cost, style = MaterialTheme.typography.titleSmall, color = ChampagneGold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ComparisonRow(
    c1: String,
    c2: String,
    c3: String,
    c4: String,
    isHeader: Boolean = false
) {
    val style = if (isHeader) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else FontWeight.Normal
    val color = if (isHeader) ChampagneGold else MaterialTheme.colorScheme.onSurface
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(c1, style = style, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.2f))
        Text(c2, style = style, fontWeight = weight, color = color, modifier = Modifier.weight(1f))
        Text(c3, style = style, fontWeight = FontWeight.SemiBold, color = if (isHeader) ChampagneGold else CobaltElectric, modifier = Modifier.weight(1f))
        Text(c4, style = style, fontWeight = weight, color = color, modifier = Modifier.weight(1.1f))
    }
}

@Composable
private fun SubscriptionTierCard(
    quote: DynamicTierQuote,
    currentTier: SubscriptionTier,
    isRecommended: Boolean,
    onSelect: () -> Unit
) {
    var expandedFormula by remember { mutableStateOf(false) }
    val tier = quote.tier
    val isActive = currentTier == tier
    val isUpgrade = tier.basePriceInr > currentTier.basePriceInr

    val borderColor = when {
        isActive -> EmeraldVerified
        isRecommended -> ChampagneGold
        else -> MaterialTheme.colorScheme.outline
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(if (isRecommended || isActive) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(tier.displayName, style = MaterialTheme.typography.titleLarge)
                    Text(tier.tagline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                when {
                    isActive -> Surface(shape = CircleShape, color = EmeraldVerified.copy(alpha = 0.2f)) {
                        Text(
                            "ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldVerified,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    isRecommended -> Surface(shape = CircleShape, color = ChampagneGold) {
                        Text(
                            "POPULAR",
                            style = MaterialTheme.typography.labelSmall,
                            color = ObsidianVoid,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = quote.formattedPrice,
                    style = MaterialTheme.typography.displaySmall,
                    color = ChampagneGold
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = quote.billingCycle.periodSuffix,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }

            if (tier.basePriceInr > 0.0) {
                Text(
                    text = "INR Base: ₹${tier.basePriceInr.toInt()} · +💎 ${tier.monthlyCredits}/mo" +
                        if (quote.billingCycle == BillingCycle.ANNUAL) " · ${quote.formattedAnnualTotal}/yr" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = CobaltElectric
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tier.highlights.forEach { bullet ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = EmeraldVerified,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(bullet, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            if (tier.basePriceInr > 0.0) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedFormula = !expandedFormula }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "View Live FX, PPP & Govt. Tax Formula",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (expandedFormula) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = "Toggle breakdown",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = expandedFormula) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BreakdownLine(
                                "Live FX (1 INR = ${String.format(Locale.US, "%.4f", quote.liveFxRateUsed)} ${quote.country.currencyCode})",
                                DynamicPricingEngine.formatCurrency(quote.baseConvertedAmount, quote.country)
                            )
                            BreakdownLine(
                                "PPP Economic Index (${String.format(Locale.US, "%.2f", quote.country.pppIndexMultiplier)}×)",
                                DynamicPricingEngine.formatCurrency(quote.pppAdjustedAmount, quote.country)
                            )
                            BreakdownLine(
                                "Macro CPI Adjustment",
                                DynamicPricingEngine.formatCurrency(quote.macroAdjustedAmount, quote.country)
                            )
                            BreakdownLine(
                                "Govt Tax (${String.format(Locale.US, "%.1f%%", quote.country.govtTaxRatePercent)})",
                                DynamicPricingEngine.formatCurrency(quote.govtTaxAmount, quote.country)
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onSelect,
                enabled = !isActive,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecommended) ChampagneGold else CobaltElectric,
                    contentColor = ObsidianVoid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("activate_plan_${tier.id.lowercase()}")
            ) {
                Text(
                    text = when {
                        isActive -> "Current Active Plan"
                        tier == SubscriptionTier.FREE -> "Switch to Starter"
                        isUpgrade -> "Upgrade to ${tier.displayName} (+💎 ${tier.monthlyCredits})"
                        else -> "Switch to ${tier.displayName} (+💎 ${tier.monthlyCredits})"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BreakdownLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
