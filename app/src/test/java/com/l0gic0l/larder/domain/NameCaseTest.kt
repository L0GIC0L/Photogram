package com.l0gic0l.larder.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NameCaseTest {
    private fun check(from: String, to: String) = assertEquals(from, to, NameCase.tidy(from))

    @Test fun namesInCapitalsGoToTitleCase() {
        check("VITAMIN D WHOLE MILK", "Vitamin D Whole Milk")
        check("COLBY JACK DELI-SLICED CHEESE", "Colby Jack Deli-Sliced Cheese")
        check("GROUND BEEF 96% LEAN | 4% FAT", "Ground Beef 96% Lean | 4% Fat")
        check("MACARONI & CHEESE", "Macaroni & Cheese")
        check("1877 MINERAL WATER", "1877 Mineral Water")
        check("BALSAMIC VINEGAR OF Modena", "Balsamic Vinegar of Modena")
        check("MERMELADA DE PIÑA", "Mermelada de Piña")
        check("UNCURED SALAME DI PARMA MILD SALAMI", "Uncured Salame di Parma Mild Salami")
    }

    @Test fun capitalsMixedIntoANameAreFixedToo() {
        check("SUPER SWEET Corn", "Super Sweet Corn")
        check("Oven Roasted TURKEY BREAST", "Oven Roasted Turkey Breast")
        check("STRAWBERRIES & CREAM Protein Shake", "Strawberries & Cream Protein Shake")
        check("wild AHI YELLOWFIN TUNA", "Wild Ahi Yellowfin Tuna")
        check("Organic Whole Milk VITAMIN D", "Organic Whole Milk Vitamin D")
        check("Bagels EVERYTHING", "Bagels Everything")
        check("CAB Ground Beef Sirloin", "CAB Ground Beef Sirloin")
    }

    @Test fun acronymsUnitsAndNamesKeepTheirShape() {
        check("NY STRIP STEAK", "NY Strip Steak")
        check("BBQ PULLED PORK 16 OZ", "BBQ Pulled Pork 16 oz")
        check("FL OATML RSN CKI 16CT", "Fl Oatml Rsn Cki 16ct")
        check("PB&J UNCRUSTABLES", "PB&J Uncrustables")
        check("M&M'S PEANUT", "M&M's Peanut")
        check("BUSH'S BEST BAKED BEANS", "Bush's Best Baked Beans")
        check("O'BRIEN POTATOES", "O'Brien Potatoes")
        check("MCCORMICK BLACK PEPPER", "McCormick Black Pepper")
        check("7UP ZERO SUGAR", "7UP Zero Sugar")
        check("V8 ORIGINAL", "V8 Original")
        check("H-E-B", "H-E-B")
        check("P.A.N", "P.A.N")
        check("ST. LOUIS STYLE RIBS", "St. Louis Style Ribs")
    }

    @Test fun namesAlreadyInMixedCaseAreLeftAlone() {
        listOf(
            "Chef's cupboard, onion recipe, soup & dip mix", "Simply Nature Organic Hummus", "iPhone Charger",
            "McCormick Grill Mates", "Bread GF", "Friendly Farms 2% Milk", "Greek Yogurt, Vanilla 32 oz", "",
        ).forEach { check(it, it) }
    }
}
