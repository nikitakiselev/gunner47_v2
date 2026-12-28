package lamp.app

/** The firmware toggles at expiry; a preset is a prediction based on the last confirmed power. */
internal enum class TimerWording(val title: String, val action: String, val hint: String) {
    ON("Таймер выключения", "Выключить", "Сейчас лампа включена. Таймер переключит питание по истечении времени."),
    OFF("Таймер включения", "Включить", "Сейчас лампа выключена. Таймер переключит питание по истечении времени."),
    UNKNOWN("Таймер питания", "Переключить", "Состояние лампы не подтверждено. Таймер переключит питание по истечении времени.");

    companion object {
        fun forPower(confirmed: Boolean?) = when (confirmed) { true -> ON; false -> OFF; null -> UNKNOWN }
    }
}
