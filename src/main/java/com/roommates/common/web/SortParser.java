package com.roommates.common.web;

import java.util.Map;
import java.util.TreeSet;

import com.roommates.common.error.InvalidRequestException;

/**
 * {@code alan,asc|desc} biçimindeki sıralamayı JPQL {@code ORDER BY} ifadesine çevirir.
 * ORDER BY parametreyle bağlanamadığı için metne yalnız izin listesindeki ifadeler girer.
 */
public final class SortParser {
    private SortParser() {
    }

    /**
     * @param sort         istemciden gelen değer; boşsa {@code defaultOrder} kullanılır
     * @param allowed      istemcinin yazdığı alan adı → JPQL ifadesi ({@code name} → {@code r.name})
     * @param defaultOrder {@code sort} ile aynı biçimde
     * @return eşit değerlerde sayfalar kaymasın diye sonuna aynı yönde {@code id} eklenmiş ifade
     */
    public static String toOrderBy(String sort, Map<String, String> allowed, String defaultOrder) {
        String istenen = sort;
        if (istenen == null || istenen.isBlank()) {
            istenen = defaultOrder;
        }

        String[] parcalar = istenen.split(",", -1);
        if (parcalar.length != 2 || !(parcalar[1].equals("asc") || parcalar[1].equals("desc"))) {
            throw new InvalidRequestException("sort biçimi alan,asc veya alan,desc olmalı");
        }

        String ifade = allowed.get(parcalar[0]);
        if (ifade == null) {
            throw new InvalidRequestException("Bu alana göre sıralanamaz; izin verilenler: "
                    + String.join(", ", new TreeSet<>(allowed.keySet())));
        }

        String yon = " ASC";
        if (parcalar[1].equals("desc")) {
            yon = " DESC";
        }
        String takmaAd = ifade.substring(0, ifade.indexOf('.') + 1);
        return ifade + yon + ", " + takmaAd + "id" + yon;
    }
}
