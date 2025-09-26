package com.peng.tingshu.search.listener;

import com.peng.tingshu.search.service.impl.ItemServiceImpl;
import org.redisson.api.RBloomFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplicationRunListener;
import org.springframework.context.ConfigurableApplicationContext;

import java.time.Duration;
import java.util.List;

/**
 * @author love_ovo
 * @ClassName BloomFilterListener.java
 * @createTime 2025年07月12日 18:40:00
 */
//@Component  --对于监听器扫描机制是没用的
//监听器属于spi机制，需要手动放进去 listener一定要用spi机制
//见下面小标题：初始化监听器对象code
public class BloomFilterListener implements SpringApplicationRunListener {

    Logger logger = LoggerFactory.getLogger(this.getClass());

    /**
     * 该方法springboot在启动过程（就包含了spring容器中应用定义的Bean对象都创建完毕）中回调
     *
     * @param context   the application context.
     * @param timeTaken the time taken to start the application or {@code null} if unknown
     *                  <p>
     *                  started方法在容器启动的过程中调用两次。
     *                  第一次是springcloud的组件调用的。  ConfigurableApplicationContext spring容器里面是没有应用中定义好的Bean对象
     *                  第二次是springboot组件调用的。  ConfigurableApplicationContext spring容器里面才有应用中定义好的Bean对象
     */
    @Override
    public void started(ConfigurableApplicationContext context, Duration timeTaken) {

        //第一次springcloud的组件调用只会加载基础的Bean，不会加载应用中的Bean
        //所以判断是否是第二次回调当前是否为springboot组件调用的（有应用中的Bean）
        boolean containsBean = context.containsBean("rBloomFilter");
        if (containsBean) {
            // 1.从spring容器中获取到布隆过滤器的Bean对象
            RBloomFilter rBloomFilter = context.getBean("rBloomFilter", RBloomFilter.class);

            if (rBloomFilter.count() == 0) {
                // 2.从spring容器中获取应用的Bean对象
                ItemServiceImpl itemServiceImpl = context.getBean("itemServiceImpl", ItemServiceImpl.class);

                // 3.获取数据
                List<Long> albumInfoIdList = itemServiceImpl.getAlbumInfoIdList();

                // 4.将数据放到布隆过滤器中
                albumInfoIdList.forEach(albumId -> {
                    rBloomFilter.add(albumId);
                });

                // 5.布隆过滤器元素是否同步进去
                logger.info("分布式布隆过滤器的元素个数：{}", rBloomFilter.count());
            }
        }
    }
}
