package com.titlani.mesh

import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.crypto.CryptoEngine.fromHex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoEngineTest {

    @Test
    fun generatedIdentitiesAreUniqueAndParseable() {
        val a = CryptoEngine.generateLocalIdentity("Ana")
        val b = CryptoEngine.generateLocalIdentity("Luis")

        assertNotEquals(a.directKey, b.directKey)
        assertTrue(a.directKey.startsWith("tit1_"))
        assertTrue(a.privateBackupKey.startsWith("titpriv_"))

        val parsed = CryptoEngine.parseDirectKey(a.directKey)
        assertNotNull(parsed)
        assertEquals(a.ed25519PublicHex, parsed!!.ed25519PublicHex)
        assertEquals(a.x25519PublicHex, parsed.x25519PublicHex)
    }

    @Test
    fun directE2eeRoundTripAndSignatureVerification() {
        val alice = CryptoEngine.generateLocalIdentity("Alice")
        val bob = CryptoEngine.generateLocalIdentity("Bob")
        val eve = CryptoEngine.generateLocalIdentity("Eve")

        val sharedAlice = CryptoEngine.deriveSharedSecret(alice.x25519PrivateHex, bob.x25519PublicHex)
        val sharedBob = CryptoEngine.deriveSharedSecret(bob.x25519PrivateHex, alice.x25519PublicHex)
        val sharedEve = CryptoEngine.deriveSharedSecret(eve.x25519PrivateHex, alice.x25519PublicHex)

        val message = "Nos vemos en la plaza a las 6 sin señal"
        val blob = CryptoEngine.encryptAesGcm(sharedAlice, message, associatedData = "pkt123")
        val sig = CryptoEngine.signEd25519(alice.ed25519PrivateHex, "pkt123|${blob.ciphertextBase64}")

        assertTrue(CryptoEngine.verifyEd25519(alice.ed25519PublicHex, "pkt123|${blob.ciphertextBase64}", sig))
        assertFalse(CryptoEngine.verifyEd25519(bob.ed25519PublicHex, "pkt123|${blob.ciphertextBase64}", sig))

        val decryptedByBob = CryptoEngine.decryptAesGcm(sharedBob, blob.ciphertextBase64, blob.nonceBase64, "pkt123")
        assertEquals(message, decryptedByBob)

        // Un tercero (Eve) no puede descifrar el mensaje
        val decryptedByEve = CryptoEngine.decryptAesGcm(sharedEve, blob.ciphertextBase64, blob.nonceBase64, "pkt123")
        assertNull(decryptedByEve)
    }

    @Test
    fun groupPseudonymHidesDirectKeyAndDiffersPerGroup() {
        val user = CryptoEngine.generateLocalIdentity("Munchi")
        val g1 = CryptoEngine.generateNewGroup("Vecinos Norte")
        val g2 = CryptoEngine.generateNewGroup("Emergencias")

        val p1 = CryptoEngine.deriveGroupPseudonym(user, g1.id)
        val p2 = CryptoEngine.deriveGroupPseudonym(user, g2.id)

        assertTrue(p1.startsWith("gp_"))
        assertNotEquals(p1, p2)
        assertFalse(p1.contains(user.ed25519PublicHex.take(8)))
        assertFalse(p1.contains(user.x25519PublicHex.take(8)))

        val parsedInvite = CryptoEngine.parseGroupInvite(g1.inviteCode)
        assertNotNull(parsedInvite)
        assertEquals(g1.id, parsedInvite!!.id)
        assertEquals(g1.symmetricKeyHex, parsedInvite.symmetricKeyHex)

        // Cifrado simetrico del grupo
        val blob = CryptoEngine.encryptAesGcm(g1.symmetricKeyHex.fromHex(), "Hola comunidad", g1.id)
        val plain = CryptoEngine.decryptAesGcm(parsedInvite.symmetricKeyHex.fromHex(), blob.ciphertextBase64, blob.nonceBase64, g1.id)
        assertEquals("Hola comunidad", plain)
    }

    @Test
    fun restoreIdentityFromPrivateBackupRecoversExactDirectKey() {
        val original = CryptoEngine.generateLocalIdentity("Munchi")
        val restored = CryptoEngine.restoreIdentityFromPrivateBackup(original.privateBackupKey, "NuevoNombre")

        assertNotNull(restored)
        assertEquals(original.directKey, restored!!.directKey)
        assertEquals(original.ed25519PublicHex, restored.ed25519PublicHex)
        assertEquals(original.x25519PublicHex, restored.x25519PublicHex)
        assertEquals("NuevoNombre", restored.displayName)

        assertNull(CryptoEngine.restoreIdentityFromPrivateBackup("tit1_not_private"))
        assertNull(CryptoEngine.restoreIdentityFromPrivateBackup("titpriv_short_key"))
    }
}
