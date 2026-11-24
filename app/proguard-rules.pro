# Typsichere Navigationsrouten (kotlinx-serialization)
-keepattributes *Annotation*, InnerClasses
-keepclassmembers class de.martin.trainingsplan.ui.nav.** { *** Companion; }
-keepclasseswithmembers class de.martin.trainingsplan.ui.nav.** { kotlinx.serialization.KSerializer serializer(...); }

# Ressourcen-Namen für Einstellungs-Optionen werden aus Enum-Klassen- und Konstantennamen gebildet (TextResolver).
-keepnames enum de.martin.trainingsplan.domain.** { *; }
-keepclassmembers enum de.martin.trainingsplan.domain.** { *; }
