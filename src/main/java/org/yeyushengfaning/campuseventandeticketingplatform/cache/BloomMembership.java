package org.yeyushengfaning.campuseventandeticketingplatform.cache;

/**
 * 布隆过滤器的外层封装接口，便于缓存门面与具体实现解耦。
 */
public interface BloomMembership {

    /**
     * 判断 id 是否可能存在；返回 false 表示一定不存在。
     */
    boolean mightContain(long id);

    /**
     * 把 id 加入布隆过滤器。
     */
    void add(long id);
}
