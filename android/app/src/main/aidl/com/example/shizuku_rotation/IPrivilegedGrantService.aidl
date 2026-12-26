package com.example.shizuku_rotation;

interface IPrivilegedGrantService {
    String grantWriteSettings(String pkg);
    void destroy();
}
