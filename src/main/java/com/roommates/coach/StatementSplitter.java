package com.roommates.coach;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bir not bölümünü, koçun beklenen madde olarak gösterebileceği ifadelere ayırır: paragrafların cümleleri ve tek tek
 * liste maddeleri. İfade, notun kendi metnidir; yalnız Markdown işaretleri atılır, ters tırnaklar kalır.
 */
final class StatementSplitter {
    private static final int EN_AZ_SOZCUK = 4;
    private static final Pattern LISTE_MADDESI = Pattern.compile("(?:- |\\d+\\. )(.*)");
    /** Kod içindeki yıldızlar kalır: {@code /api/**} bir adrestir. */
    private static final Pattern KALIN_ISARETI = Pattern.compile("(`[^`]*`)|\\*\\*");
    /** Üç nokta, kısaltma ve sıra sayısı ("13. kayıt") cümle bitirmez. */
    private static final Pattern CUMLE_SONU = Pattern.compile(
            "(?<!\\.|(?<!\\S)(?:örn|vb|vs|bkz|\\d{1,4}))[.!?](?=\\s|$)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern KURGUSAL = Pattern.compile("\\bkurgusal\\b",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    /**
     * Yanlışları sayan listenin girişi. Açıklaması olmayan tek cümlelik maddesi ("Erişim token'ları ve API anahtarları.")
     * girişi görünmeyince tersini söyler gibi okunur.
     */
    private static final Pattern YANLISLAR_GIRISI = Pattern.compile("(?:gerekenler|hatalar):$");
    /** Tamamı tırnak içinde bir soru: görüşmeciye sorulacak örnek sorular. */
    private static final Pattern TIRNAKTA_SORU = Pattern.compile("\"[^\"]*\\?\"");
    private static final String GOSTERME = "(?:bu|bun(?:u|a|da|dan|un|lar\\w*)|bura(?:da|dan|ya|dadır)|o(?= (?!an))"
            + "|on(?:u|a|da|dan|un|lar\\w*)|ora(?:da|dan|ya)|böyle|böylece|öyle)";
    /**
     * Önceki cümleye, listeye ya da kod örneğine dayanan açılışlar: tek başına anlamsız kalır ya da yanlış anlaşılırlar.
     * İlk dört sözcükteki gösterme sözcüğü ("Bu yüzden ...", "Spring de bunu yapar ...") de böyledir.
     */
    private static final Pattern GERIYE_GONDERME = Pattern.compile("(?:"
            + "(?:\\S+ ){1,3}" + GOSTERME
            + "|(?i:" + GOSTERME
            + "|ardından|sonra|ayrıca|üstelik|örneğin|altında|tersi|doğrusu|başlıcaları|unutulursa"
            + "|ilk|ikinci|ikincisi\\w*|üçüncüsü|birincisi|sonuncusu|ikisi|biri|diğeri|diğerleri"
            + "|son (?:satır|cümle|iki)|aynı (?:yolla|nedenle|iş|kod|ifadeye)"
            + "|örnek|örnekte|örnekteki|bilinen örnek|aşağıdaki"
            + "|çözüm|çözümlerden|bedeli|bedelleri|kazanç|kazancı|yararı)"
            // Not içinde anlatılan bir olayın adımları: "A sayıyı 5 yapar", "Ali kendi notunu açar"
            + "|[AB] \\S+|İki kişi|Ali|Ali'nin|Adresi"
            + ")(?=[\\s,]).*",
            Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private StatementSplitter() {
    }

    /**
     * Seçilebilir ifadeler, bölümdeki sıralarıyla. Kod blokları, başlıklar, tablolar, iki noktayla biten parçalar,
     * sorular, kurgusal örnekler, geriye gönderen ve dört sözcükten kısa ifadeler, yanlışlar listesinin açıklamasız
     * maddeleri girmez.
     */
    static List<String> split(String text) {
        List<Blok> bloklar = bloklaraAyir(text);
        List<String> ifadeler = new ArrayList<>();
        boolean yanlislarListesi = false;
        for (int i = 0; i < bloklar.size(); i++) {
            Blok blok = bloklar.get(i);
            List<String> cumleler = cumlelereAyir(blok.metin());
            List<String> parcalar = blok.madde() ? List.of(blok.metin()) : cumleler;
            String son = parcalar.getLast();
            if (!blok.madde()) {
                yanlislarListesi = YANLISLAR_GIRISI.matcher(son).find();
            } else if (yanlislarListesi && cumleler.size() == 1) {
                continue;
            }
            parcalar.stream().filter(StatementSplitter::secilebilir).forEach(ifadeler::add);
            if (son.endsWith(":") && KURGUSAL.matcher(son).find()) {
                // Örneğin kendisi: sonraki paragraf ya da bitişik listenin tamamı.
                i++;
                while (i + 1 < bloklar.size() && bloklar.get(i).madde() && bloklar.get(i + 1).madde()) {
                    i++;
                }
            }
        }
        return List.copyOf(ifadeler);
    }

    private static List<Blok> bloklaraAyir(String metin) {
        List<Blok> bloklar = new ArrayList<>();
        boolean kod = false;
        boolean devam = false;
        for (String satir : metin.lines().map(String::strip).toList()) {
            boolean kodSiniri = satir.startsWith("```");
            kod ^= kodSiniri;
            if (kod || kodSiniri || satir.isEmpty() || satir.startsWith("#") || satir.startsWith("|")) {
                devam = false;
                continue;
            }
            String temiz = KALIN_ISARETI.matcher(satir).replaceAll("$1");
            Matcher madde = LISTE_MADDESI.matcher(temiz);
            if (madde.matches()) {
                bloklar.add(new Blok(madde.group(1), true));
            } else if (devam) {
                Blok onceki = bloklar.removeLast();
                bloklar.add(new Blok(onceki.metin() + " " + temiz, onceki.madde()));
            } else {
                bloklar.add(new Blok(temiz, false));
            }
            devam = true;
        }
        return bloklar;
    }

    private static List<String> cumlelereAyir(String metin) {
        List<String> cumleler = new ArrayList<>();
        int bas = 0;
        Matcher son = CUMLE_SONU.matcher(ortulu(metin));
        while (son.find()) {
            cumleler.add(metin.substring(bas, son.end()).strip());
            bas = son.end();
        }
        if (bas < metin.length()) {
            cumleler.add(metin.substring(bas).strip());
        }
        return cumleler;
    }

    private static boolean secilebilir(String ifade) {
        String ortulu = ortulu(ifade);
        return ifade.split("\\s+").length >= EN_AZ_SOZCUK
                && !ifade.endsWith(":")
                && ortulu.indexOf('?') < 0
                && !TIRNAKTA_SORU.matcher(ifade).matches()
                && !KURGUSAL.matcher(ifade).find()
                && !GERIYE_GONDERME.matcher(ortulu).matches();
    }

    /**
     * Aynı uzunlukta metin; ters tırnak, çift tırnak ve parantez içindeki sözcükler alt çizgidir, böylece oradaki
     * noktalama görünmez. Alıntı cümleyle birlikte bitiyorsa kapanan tırnağın yerinde nokta durur.
     */
    private static String ortulu(String metin) {
        StringBuilder sonuc = new StringBuilder(metin);
        boolean kod = false;
        boolean alinti = false;
        int parantez = 0;
        for (int i = 0; i < metin.length(); i++) {
            char harf = metin.charAt(i);
            boolean acikta = !kod && !alinti && parantez == 0;
            if (harf == '`') {
                kod = !kod;
            } else if (!kod && harf == '"') {
                alinti = !alinti;
                if (!alinti && parantez == 0 && cumleyiBitirir(metin, i)) {
                    sonuc.setCharAt(i, '.');
                    continue;
                }
            } else if (!kod && !alinti && harf == '(') {
                parantez++;
            } else if (!kod && !alinti && harf == ')' && parantez > 0) {
                parantez--;
            } else if (acikta || harf == ' ') {
                continue;
            }
            sonuc.setCharAt(i, '_');
        }
        return sonuc.toString();
    }

    /** {@code söylerse?" diye} sürer; {@code kullanmadım." Uydurmak} biter. */
    private static boolean cumleyiBitirir(String metin, int tirnak) {
        String kalan = metin.substring(tirnak + 1).stripLeading();
        return tirnak > 0 && ".!?".indexOf(metin.charAt(tirnak - 1)) >= 0
                && (kalan.isEmpty() || !Character.isLowerCase(kalan.codePointAt(0)));
    }

    private record Blok(String metin, boolean madde) {
    }
}
