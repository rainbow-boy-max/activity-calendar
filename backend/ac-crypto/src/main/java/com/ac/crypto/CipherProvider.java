package com.ac.crypto;
public interface CipherProvider {
  String seal(byte[] plain, String context);
  byte[] open(String envelope, String context);
  String blindIndex(String normalized);
  String digest(byte[] data);
  int currentKeyVersion();
}
