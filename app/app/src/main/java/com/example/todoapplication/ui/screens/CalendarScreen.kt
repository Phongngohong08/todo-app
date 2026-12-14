package com.example.todoapplication.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.example.todoapplication.ui.viewmodel.CalendarEntry
import com.example.todoapplication.ui.navigation.Screen
import com.example.todoapplication.ui.theme.*
import com.example.todoapplication.ui.viewmodel.CalendarViewModel
import java.util.*

/** [TẦNG UI · MÀN HÌNH] Lịch tháng — hiển thị việc theo ngày (entriesByDay từ CalendarViewModel). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    navController: NavController,
    calendarViewModel: CalendarViewModel = viewModel(factory = CalendarViewModel.Factory)
) {
    // state.entriesByDay: map "ngày" → các mục rơi vào ngày đó (ViewModel quan sát Room, đã chiếu thêm việc lặp).
    val state by calendarViewModel.uiState.collectAsStateWithLifecycle()
    val primary = MaterialTheme.colorScheme.primary

    // State cục bộ điều khiển việc HIỂN THỊ lịch (tháng/năm đang xem, ngày đang chọn) — không đụng dữ liệu.
    // mutableIntStateOf = bản tối ưu của mutableStateOf cho kiểu Int (tránh đóng hộp).
    val today = remember { Calendar.getInstance() }
    var shownYear by remember { mutableIntStateOf(today.get(Calendar.YEAR)) }
    var shownMonth by remember { mutableIntStateOf(today.get(Calendar.MONTH)) } // 0-based
    var selectedDay by remember { mutableStateOf(CalendarViewModel.keyOf(today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH))) }


    val monthNames = listOf(
        "Tháng 1", "Tháng 2", "Tháng 3", "Tháng 4", "Tháng 5", "Tháng 6",
        "Tháng 7", "Tháng 8", "Tháng 9", "Tháng 10", "Tháng 11", "Tháng 12"
    )

    Scaffold(
        bottomBar = { BottomNavigationBar(navController, activeTab = 2) },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            // Header (Scaffold innerPadding đã bao gồm status bar)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Lịch công việc", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            }

            // Month switcher + lịch tháng + danh sách việc nằm chung 1 LazyColumn để toàn trang cuộn mượt cùng nhau
            val cal = Calendar.getInstance().apply { clear(); set(shownYear, shownMonth, 1) }
            val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
            // Monday-based offset: Calendar.MONDAY=2 → 0
            val firstDow = cal.get(Calendar.DAY_OF_WEEK)
            val offset = ((firstDow - Calendar.MONDAY) + 7) % 7

            val cells = buildList {
                repeat(offset) { add(0) }
                for (d in 1..daysInMonth) add(d)
                while (size % 7 != 0) add(0)
            }
            val selectedTasks = state.entriesByDay[selectedDay].orEmpty()

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                // Month switcher
                item(key = "month-switcher") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = {
                            if (shownMonth == 0) { shownMonth = 11; shownYear-- } else shownMonth--
                        }) { Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Tháng trước", tint = primary) }
                        Text(
                            "${monthNames[shownMonth]}, $shownYear",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            lineHeight = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(onClick = {
                            if (shownMonth == 11) { shownMonth = 0; shownYear++ } else shownMonth++
                        }) { Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Tháng sau", tint = primary) }
                    }
                }

                // Weekday labels
                item(key = "weekday-labels") {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
                        listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN").forEach { d ->
                            Text(
                                d,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                // Calendar grid
                item(key = "calendar-grid") {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                        cells.chunked(7).forEach { week ->
                            Row(modifier = Modifier.fillMaxWidth()) {
                                week.forEach { day ->
                                    Box(modifier = Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                                        if (day > 0) {
                                            val key = CalendarViewModel.keyOf(shownYear, shownMonth, day)
                                            val dayTasks = state.entriesByDay[key].orEmpty()
                                            val isToday = key == CalendarViewModel.keyOf(today.get(Calendar.YEAR), today.get(Calendar.MONTH), today.get(Calendar.DAY_OF_MONTH))
                                            val isSelected = key == selectedDay
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(2.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(
                                                        when {
                                                            isSelected -> primary
                                                            isToday -> primary.copy(alpha = 0.12f)
                                                            else -> Color.Transparent
                                                        }
                                                    )
                                                    .clickable { selectedDay = key },
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    "$day",
                                                    style = NumericDisplayStyle.copy(
                                                        fontSize = 14.sp,
                                                        lineHeight = 18.sp,
                                                        fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal
                                                    ),
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                )
                                                if (dayTasks.isNotEmpty()) {
                                                    Spacer(Modifier.height(2.dp))
                                                    Box(
                                                        modifier = Modifier
                                                            .size(5.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else priorityDotColor(dayTasks))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "divider") {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 8.dp))
                }

                // Tasks for selected day
                item(key = "selected-day-title") {
                    Text(
                        "Công việc ngày ${selectedDay.takeLast(2)}/${selectedDay.substring(5, 7)}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 6.dp)
                    )
                }

                when {
                    state.isLoading -> {
                        item(key = "loading") {
                            Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = primary)
                            }
                        }
                    }
                    selectedTasks.isEmpty() -> {
                        item(key = "empty") {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("📭", fontSize = 36.sp)
                                    Text("Không có công việc nào", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                                }
                            }
                        }
                    }
                    else -> {
                        items(selectedTasks, key = { it.task.id }) { entry ->
                            val task = entry.task
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 4.dp)
                                    .clickable {
                                        navController.navigate(Screen.TaskDetail.createRoute(task.id))
                                    }
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(priorityColor(task.priority)))
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        task.title,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun priorityDotColor(entries: List<CalendarEntry>): Color {
    return when {
        entries.any { it.task.priority == "HIGH" } -> PriorityHighColor
        entries.any { it.task.priority == "MEDIUM" } -> PriorityMediumColor
        else -> PriorityLowColor
    }
}
