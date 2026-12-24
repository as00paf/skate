package com.pafoid.skate.editor.vcs.auth

import java.util.concurrent.ConcurrentHashMap

data class GitCredential(val username: String, val secret: String) {
    override fun toString(): String = "GitCredential($username, ***)"
}

interface CredentialStore {
    val persistent: Boolean

    fun get(key: String): GitCredential?
    fun put(key: String, credential: GitCredential)
    fun delete(key: String)
}

class SessionCredentialStore : CredentialStore {
    private val entries = ConcurrentHashMap<String, GitCredential>()
    override val persistent: Boolean = false
    override fun get(key: String): GitCredential? = entries[key]
    override fun put(key: String, credential: GitCredential) {
        entries[key] = credential
    }
    override fun delete(key: String) {
        entries.remove(key)
    }
}

object CredentialStores {
    fun platformDefault(): CredentialStore = WindowsCredentialStore.createOrNull() ?: SessionCredentialStore()
}

class GitCredentials(val store: CredentialStore) {
    fun forUrl(url: String): GitCredential? = RemoteUrls.host(url)?.let { store.get(credentialKey(it)) }

    fun has(host: String): Boolean = store.get(credentialKey(host)) != null

    fun save(host: String, credential: GitCredential) = store.put(credentialKey(host), credential)

    fun signOut(host: String) = store.delete(credentialKey(host))
}

private fun credentialKey(host: String): String = "skate:git:${host.lowercase()}"
