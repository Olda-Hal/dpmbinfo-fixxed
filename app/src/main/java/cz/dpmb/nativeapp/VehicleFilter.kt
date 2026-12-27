package cz.dpmb.nativeapp

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale

object VehicleTypes {
    data class TypeDef(val type: Int, val cs: String, val en: String)

    val ALL = listOf(
        TypeDef(0, "Tramvaje", "Trams"),
        TypeDef(1, "Trolejbusy", "Trolleybuses"),
        TypeDef(2, "Autobusy - Brno", "Buses - Brno"),
        TypeDef(4, "Autobusy - regionální", "Buses - regional"),
        TypeDef(5, "Vlaky", "Trains"),
        TypeDef(3, "Lodě", "Boats")
    )
    val ALL_TYPES: Set<Int> = ALL.map { it.type }.toSet()

    fun label(ctx: Context, type: Int): String =
        ALL.firstOrNull { it.type == type }?.let { ctx.t(it.cs, it.en) } ?: ctx.t("Ostatní", "Other")
}

data class VehicleFilter(
    var types: MutableSet<Int> = VehicleTypes.ALL_TYPES.toMutableSet(),
    var lines: String = "",
    var lowFloorOnly: Boolean = false,
    var sort: Int = 0,
    var showDelayStop: Boolean = true,
    var showCourse: Boolean = true,
    var showVehicleNo: Boolean = true,
    var mapColorMode: Int = 0
) {
    fun lineTokens(): List<String> =
        lines.split(',', ';', ' ').map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }

    fun hasActiveFilters(): Boolean =
        types.size != VehicleTypes.ALL_TYPES.size || lines.isNotBlank() || lowFloorOnly

    fun matches(v: Vehicle): Boolean {
        if (!types.contains(v.lineType)) return false
        val tokens = lineTokens()
        if (tokens.isNotEmpty() && tokens.none { it == v.lineName.lowercase(Locale.ROOT) }) return false
        if (lowFloorOnly && !v.isLowFloor) return false
        return true
    }

    fun copyState(): VehicleFilter = VehicleFilter(types.toMutableSet(), lines, lowFloorOnly, sort, showDelayStop, showCourse, showVehicleNo, mapColorMode)

    companion object {
        fun filterAndSort(all: List<Vehicle>, filter: VehicleFilter): List<Vehicle> {
            val list = all.filter { filter.matches(it) }
            return when (filter.sort) {
                1 -> list.sortedBy { it.id }
                2 -> list.sortedWith(compareBy({ it.finalStopName.lowercase(Locale.ROOT).ifBlank { "￿" } }, { lineSortKey(it.lineName) }, { it.id }))
                3 -> list.sortedWith(compareByDescending<Vehicle> { it.delayMinutes }.thenBy { lineSortKey(it.lineName) }.thenBy { it.id })
                4 -> list.sortedWith(compareBy<Vehicle> { it.delayMinutes }.thenBy { lineSortKey(it.lineName) }.thenBy { it.id })
                else -> list.sortedWith(compareBy({ lineSortKey(it.lineName) }, { it.serviceName }, { it.id }))
            }
        }

        private fun lineSortKey(name: String): String {
            val digits = name.takeWhile { it.isDigit() }
            return if (digits.isNotEmpty() && digits.length == name.length) {
                String.format(Locale.ROOT, "%04d", digits.toIntOrNull() ?: 0)
            } else {
                "Z" + name.lowercase(Locale.ROOT)
            }
        }
    }
}

object VehicleFilterDialog {
    fun show(activity: Activity, state: VehicleFilter, showSort: Boolean, onApply: (VehicleFilter) -> Unit) {
        val ctx = activity
        val draft = state.copyState()

        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dp(ctx, 20f), Ui.dp(ctx, 8f), Ui.dp(ctx, 20f), Ui.dp(ctx, 8f))
        }

        fun sectionTitle(text: String): TextView = Ui.tv(ctx, text, 14f, Colors.GRAY, Ui.semibold(ctx)).apply {
            setPadding(0, Ui.dp(ctx, 10f), 0, Ui.dp(ctx, 4f))
        }

        content.addView(sectionTitle(ctx.t("Typy vozidel", "Vehicle types")))
        for (def in VehicleTypes.ALL) {
            val cb = CheckBox(ctx).apply {
                text = ctx.t(def.cs, def.en)
                textSize = 15f
                setTextColor(Colors.BLACK)
                typeface = Ui.regular(ctx)
                buttonTintList = ColorStateList.valueOf(Colors.RED)
                isChecked = draft.types.contains(def.type)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) draft.types.add(def.type) else draft.types.remove(def.type)
                }
            }
            content.addView(cb)
        }

        content.addView(sectionTitle(ctx.t("Linky", "Lines")))
        val linesEdit = EditText(ctx).apply {
            hint = ctx.t("např. 1, 4, 12", "e.g. 1, 4, 12")
            setHintTextColor(Colors.LIGHT_GRAY)
            setTextColor(Colors.BLACK)
            setTextSize(15f)
            typeface = Ui.regular(ctx)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            background = Ui.roundRect(Colors.FIELD_BG, Ui.dp(ctx, 10f).toFloat())
            setPadding(Ui.dp(ctx, 12f), Ui.dp(ctx, 10f), Ui.dp(ctx, 12f), Ui.dp(ctx, 10f))
            setText(draft.lines)
        }
        content.addView(linesEdit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val lowFloor = CheckBox(ctx).apply {
            text = ctx.t("Pouze nízkopodlažní", "Low-floor only")
            textSize = 15f
            setTextColor(Colors.BLACK)
            typeface = Ui.regular(ctx)
            buttonTintList = ColorStateList.valueOf(Colors.RED)
            isChecked = draft.lowFloorOnly
            setOnCheckedChangeListener { _, checked -> draft.lowFloorOnly = checked }
            setPadding(0, Ui.dp(ctx, 8f), 0, 0)
        }
        content.addView(lowFloor)

        if (!showSort) {
            content.addView(sectionTitle(ctx.t("Vlastnosti", "Properties")))
            val cbDelay = CheckBox(ctx).apply {
                text = ctx.t("Zobrazit zpoždění a poslední zastávku", "Show delay and last stop")
                textSize = 15f
                setTextColor(Colors.BLACK)
                typeface = Ui.regular(ctx)
                buttonTintList = ColorStateList.valueOf(Colors.RED)
                isChecked = draft.showDelayStop
                setOnCheckedChangeListener { _, c -> draft.showDelayStop = c }
            }
            val cbCourse = CheckBox(ctx).apply {
                text = ctx.t("Zobrazit číslo kurzu", "Show course number")
                textSize = 15f
                setTextColor(Colors.BLACK)
                typeface = Ui.regular(ctx)
                buttonTintList = ColorStateList.valueOf(Colors.RED)
                isChecked = draft.showCourse
                setOnCheckedChangeListener { _, c -> draft.showCourse = c }
            }
            val cbVeh = CheckBox(ctx).apply {
                text = ctx.t("Zobrazit číslo vozu", "Show vehicle number")
                textSize = 15f
                setTextColor(Colors.BLACK)
                typeface = Ui.regular(ctx)
                buttonTintList = ColorStateList.valueOf(Colors.RED)
                isChecked = draft.showVehicleNo
                setOnCheckedChangeListener { _, c -> draft.showVehicleNo = c }
            }
            content.addView(cbDelay)
            content.addView(cbCourse)
            content.addView(cbVeh)

            content.addView(sectionTitle(ctx.t("Barvení značek", "Marker colouring")))
            val colorGroup = RadioGroup(ctx).apply { orientation = RadioGroup.VERTICAL }
            val colorOptions = listOf(
                0 to ctx.t("Barva linky", "Line colour"),
                1 to ctx.t("Podle zpoždění", "By delay"),
                2 to ctx.t("Podle obsazenosti", "By occupancy")
            )
            for ((value, label) in colorOptions) {
                val rb = RadioButton(ctx).apply {
                    id = value + 2000
                    text = label
                    textSize = 15f
                    setTextColor(Colors.BLACK)
                    typeface = Ui.regular(ctx)
                    buttonTintList = ColorStateList.valueOf(Colors.RED)
                    isChecked = draft.mapColorMode == value
                }
                colorGroup.addView(rb)
            }
            colorGroup.setOnCheckedChangeListener { _, checkedId -> draft.mapColorMode = checkedId - 2000 }
            content.addView(colorGroup)
        }

        if (showSort) {
            content.addView(sectionTitle(ctx.t("Řadit podle", "Sort by")))
            val group = RadioGroup(ctx).apply { orientation = RadioGroup.VERTICAL }
            val options = listOf(
                0 to ctx.t("Linka", "Line"),
                1 to ctx.t("Číslo vozu", "Vehicle number"),
                2 to ctx.t("Konečná zastávka", "Final stop"),
                3 to ctx.t("Zpoždění (sestupně)", "Delay (descending)"),
                4 to ctx.t("Zpoždění (vzestupně)", "Delay (ascending)")
            )
            for ((value, label) in options) {
                val rb = RadioButton(ctx).apply {
                    id = value + 1000
                    text = label
                    textSize = 15f
                    setTextColor(Colors.BLACK)
                    typeface = Ui.regular(ctx)
                    buttonTintList = ColorStateList.valueOf(Colors.RED)
                    isChecked = draft.sort == value
                }
                group.addView(rb)
            }
            group.setOnCheckedChangeListener { _, checkedId -> draft.sort = checkedId - 1000 }
            content.addView(group)
        }

        val scroll = ScrollView(ctx).apply { addView(content) }
        AlertDialog.Builder(ctx)
            .setTitle(ctx.t("Filtrovat", "Filter"))
            .setView(scroll)
            .setPositiveButton(ctx.t("Použít", "Apply")) { _, _ ->
                draft.lines = linesEdit.text.toString().trim()
                onApply(draft)
            }
            .setNeutralButton(ctx.t("Obnovit výchozí", "Reset to defaults")) { _, _ ->
                onApply(VehicleFilter())
            }
            .setNegativeButton(ctx.t("Zrušit", "Cancel"), null)
            .show()
    }
}
