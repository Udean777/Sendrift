package id.sendrift.com

actual fun getPlatform(): Platform =
    object : Platform {
        override val name: String = System.getProperty("os.name")
    }
