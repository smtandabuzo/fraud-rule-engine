package com.fraudengine.payment.authority;

import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import java.io.*;

final class AuthoritySigningIdentity {
    static KeyPair loadOrCreate(Path path) throws Exception {
        var factory=KeyFactory.getInstance("Ed25519");
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            var keys=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            var temp=Files.createTempFile(path.getParent(),"identity-", ".tmp",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            try {
                Files.writeString(temp,Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded())
                        +"\n"+Base64.getEncoder().encodeToString(keys.getPublic().getEncoded())+"\n");
                // Single authority process per fixture directory; never replace an existing identity.
                Files.createLink(path,temp);
            } finally {Files.deleteIfExists(temp);}
        }
        if (!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)
                || !Files.getPosixFilePermissions(path,LinkOption.NOFOLLOW_LINKS).equals(PosixFilePermissions.fromString("rw-------")))
            throw new IOException("Invalid authority identity permissions");
        var lines=Files.readAllLines(path);
        if(lines.size()!=2)throw new IOException("Invalid authority identity");
        var keys=new KeyPair(factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(lines.get(1)))),
                factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(lines.get(0)))));
        var signer=Signature.getInstance("Ed25519");
        signer.initSign(keys.getPrivate()); signer.update(new byte[]{1});
        var signature=signer.sign();
        signer.initVerify(keys.getPublic()); signer.update(new byte[]{1});
        if(!signer.verify(signature))throw new IOException("Mismatched authority identity");
        return keys;
    }
}
