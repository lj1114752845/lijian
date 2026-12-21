import 'dart:convert';
import 'dart:typed_data';

import 'package:asn1lib/asn1lib.dart';
import 'package:pointycastle/export.dart';

/// 对齐 PC：RSA-OAEP(SHA-256) 加密口令 → Base64。
String encryptLoginPassword(String plain, String publicKeySpkiB64) {
  final der = base64Decode(publicKeySpkiB64.trim());
  final publicKey = _parseSpkiRsaPublicKey(der);
  final encryptor = OAEPEncoding.withSHA256(RSAEngine())
    ..init(true, PublicKeyParameter<RSAPublicKey>(publicKey));
  final input = Uint8List.fromList(utf8.encode(plain));
  final out = encryptor.process(input);
  return base64Encode(out);
}

RSAPublicKey _parseSpkiRsaPublicKey(Uint8List der) {
  final parser = ASN1Parser(der);
  final top = parser.nextObject() as ASN1Sequence;
  // SubjectPublicKeyInfo: algorithm, subjectPublicKey BIT STRING
  final bitString = top.elements[1] as ASN1BitString;
  final keyBytes = bitString.valueBytes().sublist(1); // skip unused bits byte
  final keyParser = ASN1Parser(Uint8List.fromList(keyBytes));
  final keySeq = keyParser.nextObject() as ASN1Sequence;
  final modulus = (keySeq.elements[0] as ASN1Integer).valueAsBigInteger;
  final exponent = (keySeq.elements[1] as ASN1Integer).valueAsBigInteger;
  return RSAPublicKey(modulus, exponent);
}
