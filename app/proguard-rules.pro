# O Firestore preenche estas classes pelo nome dos campos, e os valores dos enums são gravados
# como texto. Trocar os nomes compila normalmente, mas o app lê tudo vazio ou falha.
# Toda classe usada em toObject(), set() ou add() precisa ficar neste pacote.
-keep class com.hnrzzin.granaxp.model.** { *; }
-keepattributes Signature,RuntimeVisibleAnnotations
