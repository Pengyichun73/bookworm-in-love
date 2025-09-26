package com.atguigu.tingshu.cdc.listener;


import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;


//@Component
//@Slf4j
//public class CdcInfoListener {
//    @Autowired
//    private StringRedisTemplate redisTemplate;
//    /**
//     * 可扩展   监听重试发送3次 到了三次 记录失败原因 人工排查出错问题
//     */
//
//    @RabbitListener(bindings = @QueueBinding(value = @Queue(value = "tingshu.album.cache.delete", durable = "true"),
//            exchange = @Exchange(value = MqConst.EXCHANGE_ALBUM, durable = "true"),
//            key = "tingshu.album.cache.delete"))
//    @SneakyThrows   // SneakyThrows可以绕开编译时候的异常 但是真正在运行期间出现异常依然会抛出来
//    public void listenAlbumInfoCacheLower(String cacheKey, Message message, Channel channel) {
//        // 1.判断消息是否存在
//        if (StringUtils.isEmpty(cacheKey)) {
//            return;  // 不用消费
//        }
//        // 2.处理消息 MD5加密
//        String msgMd5 = MD5.encrypt(cacheKey);
//        // 3.消费消息
//        long deliveryTag = message.getMessageProperties().getDeliveryTag();
//        try {
//            redisTemplate.delete(cacheKey);
//            // 4.手动应答消息（将消息从队列中删除掉）
//            channel.basicAck(deliveryTag, false);
//        } catch (GuiguException e) {
//            String msgRetryKey = "msg:retry:" + msgMd5;
//            Long count = redisTemplate.opsForValue().increment(msgRetryKey);
//            // 三次重试
//            if (count >= 3) {
////                log.error("消息已经到达了重试{}次，请人工排查错误原因：{}", count, e.getMessage());
//                // 不能重试
//                channel.basicNack(deliveryTag, false, false);
//                redisTemplate.delete(msgRetryKey);
//            } else {
////                log.info("消息重试{}次", count);
//                channel.basicNack(deliveryTag, false, true);
//            }
//        } catch (Exception e) {
////            log.error("签收消息时网络出现了故障，异常原因：{}", e.getMessage());
//            channel.basicNack(deliveryTag, false, false);
//        }
//    }
//}
