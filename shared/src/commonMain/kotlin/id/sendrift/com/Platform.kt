package id.sendrift.com

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
