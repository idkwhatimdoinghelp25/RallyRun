package com.krabz.rallyrun

import java.net.URI
import java.net.URLDecoder

/** Parse only an unopened recovery email link. Never browse a pasted URL. */
object RingRecovery {
    const val HOST="bhbbxauphhvgimbwclga.supabase.co"
    fun tokenHash(link: String): String?=runCatching {
        val input=link.trim()
        require(input.length in 1..4096)
        val uri=URI(input)
        require(uri.scheme.equals("https",true) && uri.host.equals(HOST,true))
        require(uri.rawUserInfo==null && uri.port in listOf(-1,443))
        require(uri.rawPath=="/auth/v1/verify" && uri.rawFragment==null)
        val entries=(uri.rawQuery ?: error("Missing query")).split("&").map { item ->
            val parts=item.split("=",limit=2)
            require(parts.size==2)
            URLDecoder.decode(parts[0],"UTF-8") to URLDecoder.decode(parts[1],"UTF-8")
        }
        require(entries.filter { it.first=="type" }.map { it.second }==listOf("recovery"))
        val hashes=entries.filter { it.first in listOf("token","token_hash") }.map { it.second }
        require(hashes.size==1 && hashes.single().matches(Regex("[A-Za-z0-9_-]{32,512}")))
        hashes.single()
    }.getOrNull()

    fun validEmail(value: String): Boolean = value.trim().let {
        it.length in 3..254 && it.matches(Regex("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
    }
    fun validPassword(password: String,confirmation: String): Boolean =
        password.length in 8..256 && password==confirmation
}