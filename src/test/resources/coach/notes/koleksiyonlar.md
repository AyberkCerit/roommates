---
id: koleksiyonlar
title: Java Koleksiyonları
category: TECHNICAL
license: CC BY 4.0
origin: Test verisi
---

# Java Koleksiyonları

## HashMap nasıl çalışır
HashMap, anahtarın hashCode değeriyle bir kova seçer ve aynı kovadaki girdileri equals ile ayırır. Dizi dolunca kova sayısı iki katına çıkar. `sayilar.get("ad")` anahtar yoksa null döndürür.

## ArrayList ve LinkedList
ArrayList elemanları dizide tutar ve indeksle hızlı erişir. LinkedList düğümleri birbirine bağlar.

## Kod örneği
Aşağıdaki blokta başlığa benzeyen bir satır vardır.

```java
## bu satır başlık değildir
var sayilar = new HashMap<String, Integer>();
```

## Ekipte kod incelemesi
Ekip koleksiyon seçimini kod incelemesinde tartışır.

## Ekipte ölçüm
Ekip hangi listenin hızlı olduğuna ölçerek karar verir.
