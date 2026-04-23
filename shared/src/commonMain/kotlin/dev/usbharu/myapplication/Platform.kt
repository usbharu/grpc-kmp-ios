package dev.usbharu.myapplication

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform