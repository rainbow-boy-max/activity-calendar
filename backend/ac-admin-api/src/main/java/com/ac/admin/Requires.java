package com.ac.admin;
import java.lang.annotation.*;
/** 标注在后台接口方法上：@Requires("user:create") —— 由 AdminAuthInterceptor 按 RBAC 矩阵执行 */
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
public @interface Requires { String value(); }
