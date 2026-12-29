package com.ac.admin;
import java.lang.annotation.*;
/** 仅供受控 reveal 接口使用：豁免出口脱敏 Advice 的默认掩码（仍受权限+二次验证+用途+审计约束） */
@Retention(RetentionPolicy.RUNTIME) @Target(ElementType.METHOD)
public @interface AllowPlain {}
