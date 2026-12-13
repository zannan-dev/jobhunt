package com.zannan.jobhunt;

import android.graphics.Color;

/** Warm editorial notebook tokens from the original JobHunt design. */
public class Palette {
    public final boolean dark;
    public final int canvas;
    public final int paper;
    public final int card;
    public final int subtle;
    public final int ink;
    public final int secondary;
    public final int muted;
    public final int hairline;
    public final int borderStrong;
    public final int terracotta;
    public final int terracottaSoft;
    public final int terracottaBorder;
    public final int sage;
    public final int sageSoft;
    public final int sageBorder;
    public final int ochre;
    public final int ochreSoft;
    public final int ochreBorder;
    public final int plum;
    public final int plumSoft;
    public final int plumBorder;
    public final int crimson;
    public final int crimsonSoft;
    public final int crimsonBorder;
    public final int navy;
    public final int navySoft;
    public final int navyBorder;
    public final int dockBg;
    public final int toastBg;
    public final int toastText;
    public final int toastUndoBg;
    public final int toastUndoText;

    private static int c(String hex) {
        return Color.parseColor(hex);
    }

    public Palette(boolean dark) {
        this.dark = dark;
        if (!dark) {
            canvas = c("#F3EFEA");
            paper = c("#FAF8F5");
            card = c("#FFFFFF");
            subtle = c("#F2EDE4");
            ink = c("#1C1917");
            secondary = c("#57534E");
            muted = c("#6B645C");
            hairline = c("#E7E2DA");
            borderStrong = c("#D6CFC4");
            terracotta = c("#C2410C");
            terracottaSoft = c("#FFF7ED");
            terracottaBorder = c("#FED7AA");
            sage = c("#15803D");
            sageSoft = c("#F0FDF4");
            sageBorder = c("#BBF7D0");
            ochre = c("#B45309");
            ochreSoft = c("#FFFBEB");
            ochreBorder = c("#FDE68A");
            plum = c("#6D28D9");
            plumSoft = c("#F5F3FF");
            plumBorder = c("#DDD6FE");
            crimson = c("#B91C1C");
            crimsonSoft = c("#FEF2F2");
            crimsonBorder = c("#FECACA");
            navy = c("#1E3A8A");
            navySoft = c("#EFF6FF");
            navyBorder = c("#BFDBFE");
            dockBg = c("#FFFFFF");
            toastBg = c("#292420");
            toastText = c("#FAF8F5");
            toastUndoBg = c("#C2410C");
            toastUndoText = c("#FFFFFF");
        } else {
            canvas = c("#141210");
            paper = c("#171412");
            card = c("#1E1B18");
            subtle = c("#26211D");
            ink = c("#F5F2EB");
            secondary = c("#D6D3CD");
            muted = c("#A8A096");
            hairline = c("#302B26");
            borderStrong = c("#4A423A");
            terracotta = c("#EA580C");
            terracottaSoft = c("#2E190E");
            terracottaBorder = c("#7C2D12");
            sage = c("#22C55E");
            sageSoft = c("#0F2617");
            sageBorder = c("#14532D");
            ochre = c("#F59E0B");
            ochreSoft = c("#291D0A");
            ochreBorder = c("#78350F");
            plum = c("#A78BFA");
            plumSoft = c("#1E1633");
            plumBorder = c("#4C1D95");
            crimson = c("#F87171");
            crimsonSoft = c("#2B1111");
            crimsonBorder = c("#7F1D1D");
            navy = c("#60A5FA");
            navySoft = c("#172554");
            navyBorder = c("#1D4ED8");
            dockBg = c("#1E1B18");
            toastBg = c("#26211D");
            toastText = c("#FAF8F5");
            toastUndoBg = c("#F97316");
            toastUndoText = c("#141210");
        }
    }
}
