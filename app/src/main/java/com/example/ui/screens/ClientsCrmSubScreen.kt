package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ClientProfileSummary
import com.example.data.StudioArabicSearch
import com.example.data.StudioDigits
import com.example.data.StudioPhoneUtils
import com.example.data.StudioProfile
import com.example.receipt.ReceiptGenerator
import com.example.ui.components.BookingListCard
import com.example.ui.components.PhoneActionPickerDialog
import com.example.ui.components.PhonePickerRequest
import com.example.ui.components.StudioSectionHeader
import com.example.ui.components.dispatchPhoneAction
import com.example.ui.components.semanticAmberColor
import com.example.ui.components.semanticEmeraldColor
import com.example.ui.i18n.tr
import com.example.ui.theme.MoneyFontFamily
import com.example.ui.theme.LocalStudioTheme
import com.example.ui.theme.StudioDarkAmber
import com.example.ui.theme.StudioDarkEmerald

@Composable
internal fun ClientsCrmSubScreen(
    allClients: List<ClientProfileSummary>,
    profile: StudioProfile,
    onBookingClick: (String) -> Unit,
    onCreateBookingForClient: (clientName: String, clientPhone: String) -> Unit,
    onBack: () -> Unit,
    isTabActive: Boolean = true,
    isTabActiveProvider: (() -> Boolean)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currency = profile.currency.ifBlank { "ج.م" }
    val studioTheme = LocalStudioTheme.current
    val emerald = semanticEmeraldColor()
    val amber = semanticAmberColor()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedClientKey by rememberSaveable { mutableStateOf<String?>(null) }
    var phonePickerRequest by remember { mutableStateOf<PhonePickerRequest?>(null) }
    val directoryListState = rememberLazyListState()

    val selectedClient = remember(allClients, selectedClientKey) {
        selectedClientKey?.let { key -> allClients.firstOrNull { it.key == key } }
    }

    if (selectedClient != null) {
        val clientPhones = remember(selectedClient.phone, selectedClient.phone2) {
            StudioPhoneUtils.extractPhones(selectedClient.phone, selectedClient.phone2)
        }
        ScopedTabBackHandler(
            isTabActiveProvider = isTabActiveProvider ?: { isTabActive },
            hasBackTarget = true,
            onBack = { selectedClientKey = null }
        )
        ClientDetailView(
            client = selectedClient,
            currency = currency,
            onBack = { selectedClientKey = null },
            onCall = {
                dispatchPhoneAction(
                    context = context,
                    clientName = selectedClient.name,
                    phones = clientPhones
                ) { phonePickerRequest = it }
            },
            onWhatsApp = {
                dispatchPhoneAction(
                    context = context,
                    clientName = selectedClient.name,
                    phones = clientPhones,
                    whatsappMessage = ""
                ) { phonePickerRequest = it }
            },
            onCreateBooking = {
                onCreateBookingForClient(
                    selectedClient.name,
                    StudioPhoneUtils.formatSheetPhoneColumn(selectedClient.phone, selectedClient.phone2)
                        .ifBlank { clientPhones.joinToString(" / ") }
                )
            },
            onBookingClick = onBookingClick,
            modifier = modifier
        )
        phonePickerRequest?.let { req ->
            PhoneActionPickerDialog(
                request = req,
                onSelectPhone = { chosen ->
                    phonePickerRequest = null
                    val waMsg = req.whatsappMessage
                    if (waMsg != null) {
                        ReceiptGenerator.openWhatsAppDirect(context, chosen, waMsg)
                    } else {
                        ReceiptGenerator.dialClient(context, chosen)
                    }
                },
                onDismiss = { phonePickerRequest = null }
            )
        }
        return
    }

    val filteredClients = remember(allClients, searchQuery) {
        val normQuery = StudioArabicSearch.normalize(searchQuery)
        if (normQuery.isEmpty()) {
            allClients
        } else {
            allClients.filter { normQuery in it.searchWords }
        }
    }
    val vipCount = remember(allClients) { allClients.count { it.isVip } }

    LazyColumn(
        state = directoryListState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("العملاء", "Clients"), onBack = onBack) }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.weight(1f).heightIn(min = 76.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tr("إجمالي العملاء", "Total Clients"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${allClients.size}",
                            fontFamily = MoneyFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Surface(
                    modifier = Modifier.weight(1f).heightIn(min = 76.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = studioTheme.accent.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, studioTheme.accent.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = tr("عملاء VIP (أكثر من حجز)", "VIP Clients (2+ bookings)"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "$vipCount",
                            fontFamily = MoneyFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = LocalStudioTheme.current.accentText
                        )
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(60) },
                placeholder = { Text(tr("ابحث باسم العميل أو رقم الهاتف...", "Search by client name or phone...")) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = tr("مسح البحث", "Clear search"))
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().testTag("clients_crm_search_input")
            )
        }

        if (filteredClients.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Outlined.PeopleOutline, contentDescription = null, tint = studioTheme.accent, modifier = Modifier.size(40.dp))
                        Text(tr("لا يوجد عملاء مطابقون", "No matching clients"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = tr(
                                "يتم تجميع دليل العملاء تلقائياً من حجوزاتك المسجلة مع تمييز العملاء الدائمين (VIP).",
                                "Your clients directory is built automatically from your bookings, highlighting repeat VIP clients."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            item {
                StudioSectionHeader(
                    title = tr("العملاء (${filteredClients.size})", "Clients (${filteredClients.size})")
                )
            }
            items(
                items = filteredClients,
                key = { it.key },
                contentType = { "client_card" }
            ) { client ->
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (client.isVip) studioTheme.accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { selectedClientKey = client.key }
                        .testTag("crm_client_card_${client.key}")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = client.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (client.isVip) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = studioTheme.accent
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Icon(Icons.Filled.Star, contentDescription = "VIP", tint = studioTheme.onAccent, modifier = Modifier.size(11.dp))
                                                Text("VIP", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = studioTheme.onAccent, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                                val displayPhones = remember(client.phone, client.phone2) {
                                    StudioPhoneUtils.formatDisplayPhones(client.phone, client.phone2)
                                }
                                ClientHints(client, amber)
                                if (displayPhones.isNotBlank()) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            text = displayPhones,
                                            fontFamily = MoneyFontFamily,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = tr(
                                        "${client.bookingCount} حجز",
                                        if (client.bookingCount == 1) "1 booking" else "${client.bookingCount} bookings"
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr(
                                    "المدفوع: ${ReceiptGenerator.formatMoney(client.totalPaid, currency)}",
                                    "Paid: ${ReceiptGenerator.formatMoney(client.totalPaid, currency)}"
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = emerald,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = if (client.totalRemaining > 0.0) {
                                    tr(
                                        "المتبقي: ${ReceiptGenerator.formatMoney(client.totalRemaining, currency)}",
                                        "Due: ${ReceiptGenerator.formatMoney(client.totalRemaining, currency)}"
                                    )
                                } else {
                                    tr("خالص ✓", "Paid ✓")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (client.totalRemaining > 0.0) amber else emerald,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientHints(client: ClientProfileSummary, tint: Color) {
    if (client.maybeRepeated) Text(
        text = tr(
            "في أوردرين في نفس اليوم بنفس السعر. لو واحد منهم مكرر، امسحه.",
            "Two orders on the same day at the same price. If one is a repeat, delete it."
        ),
        style = MaterialTheme.typography.bodySmall,
        color = tint
    )
    if (client.maybeSeveralPeople) Text(
        text = tr(
            "نفس الاسم من غير تليفون: ممكن يكونوا أكتر من شخص. اكتب التليفون في الأوردر وهيتفصلوا.",
            "Same name with no phone: may be different people. Add the phone to the order and they will separate."
        ),
        style = MaterialTheme.typography.bodySmall,
        color = tint
    )
}

@Composable
private fun ClientDetailView(
    client: ClientProfileSummary,
    currency: String,
    onBack: () -> Unit,
    onCall: () -> Unit,
    onWhatsApp: () -> Unit,
    onCreateBooking: () -> Unit,
    onBookingClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val studioTheme = LocalStudioTheme.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { SubScreenTopBar(title = tr("ملف العميل", "Client Profile"), onBack = onBack) }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, studioTheme.heroAccent.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(listOf(studioTheme.heroStart, studioTheme.heroEnd)))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = client.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            val detailPhones = remember(client.phone, client.phone2) {
                                StudioPhoneUtils.extractPhones(client.phone, client.phone2)
                            }
                            ClientHints(client, studioTheme.heroAccent)
                            if (detailPhones.isNotEmpty()) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        text = detailPhones.joinToString(" / "),
                                        fontFamily = MoneyFontFamily,
                                        fontSize = 13.sp,
                                        color = studioTheme.heroAccent
                                    )
                                }
                            }
                        }
                        if (client.isVip) {
                            Surface(shape = RoundedCornerShape(999.dp), color = studioTheme.accent) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(Icons.Filled.Star, contentDescription = null, tint = studioTheme.onAccent, modifier = Modifier.size(14.dp))
                                    Text(tr("عميل VIP", "VIP Client"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold, color = studioTheme.onAccent)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("الحجوزات", "Bookings"), style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8B2A6))
                            Text("${client.bookingCount}", fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                        }
                        Column(modifier = Modifier.weight(1.3f)) {
                            Text(tr("إجمالي المدفوع", "Total Paid"), style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8B2A6))
                            Text(ReceiptGenerator.formatMoney(client.totalPaid, currency), fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = StudioDarkEmerald)
                        }
                        Column(modifier = Modifier.weight(1.3f)) {
                            Text(tr("المتبقي", "Remaining"), style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8B2A6))
                            Text(ReceiptGenerator.formatMoney(client.totalRemaining, currency), fontFamily = MoneyFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (client.totalRemaining > 0.0) StudioDarkAmber else StudioDarkEmerald)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val actionPhones = remember(client.phone, client.phone2) {
                            StudioPhoneUtils.extractPhones(client.phone, client.phone2)
                        }
                        if (actionPhones.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onCall,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = tr("اتصال", "Call"), tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("اتصال", "Call"), color = Color.White)
                            }
                            OutlinedButton(
                                onClick = onWhatsApp,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, StudioDarkEmerald),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = tr("واتساب", "WhatsApp"), tint = StudioDarkEmerald, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(tr("واتساب", "WhatsApp"), color = StudioDarkEmerald)
                            }
                        }
                    }

                    Button(
                        onClick = onCreateBooking,
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = studioTheme.accent, contentColor = studioTheme.onAccent),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("crm_new_booking_for_client_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(tr("حجز جديد لهذا العميل", "New Booking for Client"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        item {
            StudioSectionHeader(
                title = tr("سجل حجوزات العميل (${client.bookings.size})", "Client Booking History (${client.bookings.size})"),
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(
            items = client.bookings,
            key = { it.id.ifBlank { it.receiptNumber } },
            contentType = { "client_booking_card" }
        ) { booking ->
            BookingListCard(
                booking = booking,
                currency = currency,
                onClick = { onBookingClick(booking.id) }
            )
        }
    }
}
