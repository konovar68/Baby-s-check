package ru.babycheck

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

internal enum class DiaryScreen(val label: String, val glyph: DiaryGlyph, val tint: DiaryTint) {
    TODAY("Сегодня", DiaryGlyph.SUN, Butter),
    DIARY("Дневник", DiaryGlyph.BOOK, Lilac),
    CHARTS("Графики", DiaryGlyph.CHART, Mint),
    PLANS("Планы", DiaryGlyph.CALENDAR, Peach),
    WELLBEING("Самочувствие", DiaryGlyph.HEART, Rose),
    MEDICAL("Медкарта", DiaryGlyph.BOOK, Sky),
    SKILLS("Умелки", DiaryGlyph.SPARK, Butter),
    SIZES("Размеры", DiaryGlyph.PROFILE, Rose),
    TEETH("Зубы", DiaryGlyph.TOOTH, Mint),
    FOOD("Прикорм", DiaryGlyph.FOOD, Butter),
    ADVICE("Советы", DiaryGlyph.SPARK, Sky),
    DATA("Данные", DiaryGlyph.ARCHIVE, Lilac),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DiaryChrome(
    screen: DiaryScreen,
    profileName: String,
    profileAge: String?,
    busy: Boolean,
    select: (DiaryScreen) -> Unit,
    onMenuOpened: () -> Unit,
    openProfile: () -> Unit,
    openReminders: (() -> Unit)?,
    body: @Composable ColumnScope.() -> Unit,
) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 900.dp) {
            Row(Modifier.fillMaxSize()) {
                Surface(Modifier.width(264.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    DiarySections(screen, profileName, profileAge, busy, select, openProfile)
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                DiaryPage(Modifier.weight(1f), screen, busy, openMenu = null, openProfile, openReminders, body)
            }
        } else {
            val sheetWidth = (maxWidth - 40.dp).coerceIn(220.dp, 320.dp)
            ModalNavigationDrawer(
                drawerState = drawer,
                gesturesEnabled = drawer.isOpen,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerState = drawer,
                        modifier = Modifier.width(sheetWidth),
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DiarySections(
                            screen, profileName, profileAge, busy,
                            select = {
                                select(it)
                                scope.launch { drawer.close() }
                            },
                            openProfile = {
                                scope.launch { drawer.close() }
                                openProfile()
                            },
                            close = { scope.launch { drawer.close() } },
                        )
                    }
                },
            ) {
                DiaryPage(
                    Modifier.fillMaxSize(), screen, busy,
                    openMenu = {
                        onMenuOpened()
                        scope.launch { drawer.open() }
                    },
                    openProfile, openReminders, body,
                )
            }
        }
    }
}

@Composable
private fun DiaryPage(
    modifier: Modifier,
    screen: DiaryScreen,
    busy: Boolean,
    openMenu: (() -> Unit)?,
    openProfile: () -> Unit,
    openReminders: (() -> Unit)?,
    body: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().displayCutoutPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 760.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (openMenu != null) {
                    ChromeButton(DiaryGlyph.MENU, "Открыть меню", Lilac, openMenu)
                }
                Column(Modifier.weight(1f)) {
                    Text(androidx.compose.ui.res.stringResource(R.string.diary_launcher_name), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(screen.label, style = MaterialTheme.typography.headlineSmall)
                }
                if (openReminders != null) ChromeButton(DiaryGlyph.BELL, "Напоминания", Butter, openReminders, enabled = !busy)
                ChromeButton(DiaryGlyph.PROFILE, "Профиль", Rose, openProfile, enabled = !busy)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), content = body)
        }
    }
}

@Composable
private fun DiarySections(
    screen: DiaryScreen,
    profileName: String,
    profileAge: String?,
    busy: Boolean,
    select: (DiaryScreen) -> Unit,
    openProfile: () -> Unit,
    close: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().displayCutoutPadding()
            .verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DiarySticker(DiaryGlyph.SPARK, Lilac, Modifier.size(44.dp))
            Text(androidx.compose.ui.res.stringResource(R.string.diary_launcher_name), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (close != null) ChromeButton(DiaryGlyph.CLOSE, "Закрыть меню", Lilac, close)
        }
        Surface(
            onClick = openProfile, enabled = !busy, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            shape = MaterialTheme.shapes.medium, color = Rose.surface,
        ) {
            Row(
                Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DiarySticker(DiaryGlyph.PROFILE, Rose, Modifier.size(38.dp))
                Column(Modifier.weight(1f)) {
                    Text(profileName, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(profileAge ?: "Профиль", style = MaterialTheme.typography.bodySmall, color = Rose.ink)
                }
                DiaryIcon(DiaryGlyph.CHEVRON, Rose.ink, Modifier.size(17.dp))
            }
        }
        DiaryScreen.entries.forEach { destination ->
            NavigationDrawerItem(
                label = { Text(destination.label, style = MaterialTheme.typography.titleMedium) },
                selected = screen == destination,
                onClick = { select(destination) },
                icon = { DiarySticker(destination.glyph, destination.tint, Modifier.size(36.dp)) },
                shape = MaterialTheme.shapes.medium,
                colors = NavigationDrawerItemDefaults.colors(
                    selectedContainerColor = Lilac.sticker,
                    selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}

@Composable
private fun ChromeButton(glyph: DiaryGlyph, label: String, tint: DiaryTint, click: () -> Unit, enabled: Boolean = true) {
    Surface(
        onClick = click,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics {
            contentDescription = label
            role = Role.Button
        },
        shape = MaterialTheme.shapes.medium,
        color = tint.surface,
    ) {
        Box(contentAlignment = Alignment.Center) { DiaryIcon(glyph, tint.ink) }
    }
}

@Composable
internal fun DiarySticker(glyph: DiaryGlyph, tint: DiaryTint, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.size(36.dp), shape = MaterialTheme.shapes.small, color = tint.sticker) {
        Box(contentAlignment = Alignment.Center) { DiaryIcon(glyph, tint.ink) }
    }
}
