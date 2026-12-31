@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.emreaydindev.itudiary

import com.emreaydindev.itudiary.data.DocumentAccess
import com.emreaydindev.itudiary.data.FileStore
import com.emreaydindev.itudiary.data.PickedDocument
import com.emreaydindev.itudiary.data.SecretStore
import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGRectMake
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.writeToFile
import platform.PDFKit.PDFDocument
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIDocumentInteractionControllerDelegateProtocol
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject
import platform.posix.memcpy

internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

internal fun NSData.toByteArray(): ByteArray {
    val result = ByteArray(length.toInt())
    if (result.isNotEmpty()) result.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return result
}

class IosFiles : FileStore {
    private val root = NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String + "/data"

    fun path(path: String) = "$root/$path"

    override suspend fun read(path: String): ByteArray? = withContext(Dispatchers.IO) {
        NSData.dataWithContentsOfFile(path(path))?.toByteArray()
    }

    override suspend fun write(path: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val target = path(path)
        NSFileManager.defaultManager.createDirectoryAtPath(target.substringBeforeLast('/'), true, null, null)
        check(bytes.toNSData().writeToFile(target, atomically = true)) { "Could not save $path" }
    }

    override suspend fun delete(path: String) {
        withContext(Dispatchers.IO) { NSFileManager.defaultManager.removeItemAtPath(path(path), null) }
    }
}

/** The iOS Keychain. Items stay on this device and are readable by background work after the first unlock. */
class KeychainSecrets : SecretStore {

    override fun get(key: String): String? = memScoped {
        withQuery(key) { query ->
            CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
            val found = alloc<CFTypeRefVar>()
            if (SecItemCopyMatching(query, found.ptr) != errSecSuccess) return@withQuery null
            (CFBridgingRelease(found.value) as? NSData)?.toByteArray()?.decodeToString()
        }
    }

    override fun set(key: String, value: String?) {
        withQuery(key) { SecItemDelete(it) }
        if (value == null) return
        val status = withQuery(key) { query ->
            val data = CFBridgingRetain(value.encodeToByteArray().toNSData())
            CFDictionaryAddValue(query, kSecValueData, data)
            CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            SecItemAdd(query, null).also { CFRelease(data) }
        }
        check(status == errSecSuccess) { "Keychain error $status" }
    }

    private fun <T> withQuery(key: String, block: (CFMutableDictionaryRef?) -> T): T {
        val query = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        val service = CFBridgingRetain("com.emreaydindev.itudiary")
        val account = CFBridgingRetain(key)
        CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(query, kSecAttrService, service)
        CFDictionaryAddValue(query, kSecAttrAccount, account)
        // The dictionary holds its own references.
        CFRelease(service)
        CFRelease(account)
        try {
            return block(query)
        } finally {
            CFRelease(query)
        }
    }
}

internal fun topViewController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (top?.presentedViewController != null) top = top.presentedViewController
    return top
}

class IosDocuments(private val files: IosFiles) : DocumentAccess {
    // UIKit holds delegates weakly, so they are kept here while in use.
    private var pickerDelegate: NSObject? = null
    private var preview: UIDocumentInteractionController? = null
    private var previewDelegate: PreviewDelegate? = null

    override suspend fun pick(): PickedDocument? = withContext(Dispatchers.Main) {
        val url = suspendCancellableCoroutine<NSURL?> { waiting ->
            val delegate = PickerDelegate { if (waiting.isActive) waiting.resume(it) }
            pickerDelegate = delegate
            val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeItem), asCopy = true)
            picker.delegate = delegate
            val top = topViewController()
            if (top == null) waiting.resume(null) else top.presentViewController(picker, true, null)
        }
        pickerDelegate = null
        if (url == null) null else withContext(Dispatchers.IO) {
            NSData.dataWithContentsOfURL(url)?.let { PickedDocument(url.lastPathComponent ?: "file", it.toByteArray()) }
        }
    }

    override fun open(path: String): Boolean {
        val host = topViewController() ?: return false
        val controller = UIDocumentInteractionController.interactionControllerWithURL(NSURL.fileURLWithPath(files.path(path)))
        val delegate = PreviewDelegate(host)
        controller.delegate = delegate
        preview = controller
        previewDelegate = delegate
        return controller.presentPreviewAnimated(true) ||
            controller.presentOptionsMenuFromRect(CGRectMake(0.0, 0.0, 1.0, 1.0), host.view, true)
    }

    override suspend fun pdfText(path: String): String? = withContext(Dispatchers.IO) {
        PDFDocument(NSURL.fileURLWithPath(files.path(path))).string
    }
}

private class PickerDelegate(private val onResult: (NSURL?) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) =
        onResult(didPickDocumentsAtURLs.firstOrNull() as? NSURL)

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) = onResult(null)
}

private class PreviewDelegate(private val host: UIViewController) : NSObject(), UIDocumentInteractionControllerDelegateProtocol {
    override fun documentInteractionControllerViewControllerForPreview(controller: UIDocumentInteractionController): UIViewController = host
}
