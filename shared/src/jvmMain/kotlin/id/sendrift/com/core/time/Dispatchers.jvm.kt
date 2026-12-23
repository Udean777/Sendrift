package id.sendrift.com.core.time

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

actual val platformIoDispatcher: CoroutineDispatcher = Dispatchers.IO
