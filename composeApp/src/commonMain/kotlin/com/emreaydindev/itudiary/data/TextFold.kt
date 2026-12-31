package com.emreaydindev.itudiary.data

/**
 * Lowercase without Turkish or accent differences, one output character per input character,
 * so positions in the folded text are valid in the original.
 */
fun fold(text: String): String = buildString(text.length) {
    for (c in text) append(foldChar(c))
}

private fun foldChar(c: Char): Char = when (c) {
    'I', 'İ', 'ı', 'î', 'Î' -> 'i'
    'ş', 'Ş' -> 's'
    'ğ', 'Ğ' -> 'g'
    'ç', 'Ç' -> 'c'
    'ö', 'Ö' -> 'o'
    'ü', 'Ü', 'û', 'Û' -> 'u'
    'â', 'Â' -> 'a'
    '\u00a0', '\n', '\t', '\r' -> ' '
    else -> c.lowercaseChar()
}

/** "blg101e" and "BLG 101E" both become "BLG101E". */
fun codeKey(code: String): String = code.filterNot { it.isWhitespace() }.uppercase()
