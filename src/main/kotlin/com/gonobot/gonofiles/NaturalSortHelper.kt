package com.gonobot.gonofiles

import java.util.Locale

object NaturalSortHelper {

    fun compareNames(a: String, b: String): Int {
        val s1 = a.lowercase(Locale.US)
        val s2 = b.lowercase(Locale.US)
        var i1 = 0
        var i2 = 0

        while (i1 < s1.length && i2 < s2.length) {
            val c1 = s1[i1]
            val c2 = s2[i2]

            if (c1.isDigit() && c2.isDigit()) {
                var end1 = i1
                while (end1 < s1.length && s1[end1].isDigit()) end1++
                var end2 = i2
                while (end2 < s2.length && s2[end2].isDigit()) end2++

                val numStr1 = s1.substring(i1, end1).trimStart('0')
                val numStr2 = s2.substring(i2, end2).trimStart('0')

                if (numStr1.length != numStr2.length) {
                    return numStr1.length - numStr2.length
                }
                val cmpDigits = numStr1.compareTo(numStr2)
                if (cmpDigits != 0) {
                    return cmpDigits
                }

                val rawLenDiff = (end1 - i1) - (end2 - i2)
                if (rawLenDiff != 0) {
                    return rawLenDiff
                }

                i1 = end1
                i2 = end2
            } else {
                if (c1 != c2) {
                    return c1 - c2
                }
                i1++
                i2++
            }
        }
        return s1.length - s2.length
    }
}