package pl.mojzegarpogoda.app.util

import java.time.LocalDate

object PolishCalendarHelper {
    private val holidays = mapOf(
        "01-01" to "Nowy Rok",
        "01-06" to "Trzech Króli",
        "05-01" to "Święto Pracy",
        "05-03" to "Święto Konstytucji 3 Maja",
        "08-15" to "Wniebowzięcie NMP",
        "11-01" to "Wszystkich Świętych",
        "11-11" to "Święto Niepodległości",
        "12-25" to "Boże Narodzenie",
        "12-26" to "Drugi dzień Świąt"
    )

    private val nameDays = mapOf(
        "01-01" to "Mieczysława, Mieszka",
        "01-02" to "Izydora, Grzegorza",
        "01-15" to "Pawła, Arnolda",
        "01-21" to "Agnieszki, Jarosława",
        "02-02" to "Marii, Miłosława",
        "02-14" to "Walentego, Cyryla",
        "03-08" to "Beaty, Wincentego",
        "03-19" to "Józefa, Bogdana",
        "04-23" to "Jerzego, Wojciecha",
        "05-03" to "Marii, Aleksandra",
        "05-15" to "Zofii, Nadziei",
        "06-24" to "Jana, Danuty",
        "06-29" to "Piotra, Pawła",
        "07-26" to "Anny, Mirosławy",
        "08-15" to "Marii, Napoleona",
        "09-29" to "Michała, Gabriela",
        "10-15" to "Teresy, Jadwigi",
        "11-11" to "Marcina, Bartłomieja",
        "11-30" to "Andrzeja, Konstantego",
        "12-04" to "Barbary, Krystiana",
        "12-06" to "Mikołaja, Jaremy",
        "12-13" to "Łucji, Otylii",
        "12-14" to "Alfreda, Izydora",
        "12-15" to "Celiny, Waleriana",
        "12-16" to "Albiny, Zdzisławy",
        "12-24" to "Adama, Ewy",
        "12-31" to "Sylwestra, Melanii"
    )

    fun getExtraDateLabel(date: LocalDate = LocalDate.now()): String {
        val key = "%02d-%02d".format(date.monthValue, date.dayOfMonth)
        holidays[key]?.let { return "Święto: $it" }
        nameDays[key]?.let { return "Imieniny: $it" }
        return ""
    }
}
