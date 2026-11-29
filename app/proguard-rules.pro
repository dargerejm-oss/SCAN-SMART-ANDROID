# Scan Smart : allegement de l'APK (R8). On enleve le code inutilise sans renommer les classes.
-dontobfuscate
# L'appli elle-meme (recepteur de la mise a jour declare dans le manifeste)
-keep class com.jmdargere.scansmart.** { *; }
