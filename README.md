# Przezroczysty Zegar & Pogoda (Android)

Lekka, pozbawiona reklam aplikacja na Androida z responsywnym widżetem na ekran główny (od `2x1` przez `4x3` po `5x3` i `5x4`).

## Funkcje
- **Responsywny widżet (Jetpack Glance):** Automatycznie dopasowuje układ do szerokości (4 lub 5 kolumn) i wysokości na pulpicie.
- **Strefy kliknięć (Hotspots):**
  - Kliknięcie w godzinę / ikonę budzika otwiera systemowy **Zegar i Alarmy**.
  - Kliknięcie w datę / wydarzenie otwiera **Kalendarz Google**.
  - Kliknięcie w temperaturę / prognozę otwiera pełny **ekran pogodowy aplikacji**.
  - Kliknięcie w ikonę odświeżania pobiera nową lokalizację GPS i pogodę.
- **Dodatki w pakiecie:**
  1. Jakość powietrza (AQI / Smog) na żywo z Open-Meteo.
  2. Inteligentna podpowiedź o opadach i przymrozkach.
  3. Polskie imieniny, święta oraz odliczanie do kolejnego wydarzenia.
  4. Auto-kontrast widżetu po zachodzie słońca + suwak przezroczystości.

## Jak wygenerować plik APK na GitHubie?
1. Utwórz nowe repozytorium na GitHubie i wrzuć do niego wszystkie pliki z tego folderu (w tym ukryty folder `.github`).
2. Przejdź do zakładki **Actions** w swoim repozytorium.
3. Poczekaj ok. 3–4 minuty na zakończenie zadania **Build Android APK**.
4. Kliknij w zakończone zadanie i na dole strony w sekcji **Artifacts** pobierz **app-debug**.
