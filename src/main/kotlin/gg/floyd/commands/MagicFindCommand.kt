package gg.floyd.commands

import com.github.stivais.commodore.Commodore
import gg.floyd.features.impl.render.FloydItemSearch

val magicFindCommand = Commodore("mf") {
    runs { FloydItemSearch.scanMagicFind() }
}
