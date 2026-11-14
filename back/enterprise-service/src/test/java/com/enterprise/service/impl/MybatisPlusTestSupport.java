package com.enterprise.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;

/**
 * WO-09：纯单元测试下初始化 MyBatis-Plus 的实体元数据缓存。
 *
 * <p>{@code LambdaQueryWrapper} 解析方法引用列名时需要 {@code TableInfo}；
 * 这里只做实体元数据初始化，<b>不连接任何数据库</b>。</p>
 */
final class MybatisPlusTestSupport {

    private static final MapperBuilderAssistant BUILDER_ASSISTANT =
            new MapperBuilderAssistant(new MybatisConfiguration(), "");

    private MybatisPlusTestSupport() {
    }

    static synchronized void initTableInfo(Class<?>... entities) {
        for (Class<?> entity : entities) {
            if (TableInfoHelper.getTableInfo(entity) == null) {
                TableInfoHelper.initTableInfo(BUILDER_ASSISTANT, entity);
            }
        }
    }
}
