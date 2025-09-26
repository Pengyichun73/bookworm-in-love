package com.peng.tingshu.dispatch.job;

import com.baomidou.mybatisplus.core.toolkit.Assert;
import com.peng.tingshu.common.result.Result;
import com.peng.tingshu.dispatch.mapper.XxlJobLogMapper;
import com.peng.tingshu.model.dispatch.XxlJobLog;
import com.peng.tingshu.search.client.SearchFeignClient;
import com.peng.tingshu.user.client.UserInfoFeignClient;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.Date;

@Slf4j
@Component
public class DispatchJobHandler {

    @Autowired
    private SearchFeignClient searchFeignClient;
    @Autowired
    private UserInfoFeignClient userInfoFeignClient;
    @Autowired
    private XxlJobLogMapper xxlJobLogMapper;

    @XxlJob("distroScheduleUpdateRankingHandler")
    public void distroScheduleUpdateRanking(){

        XxlJobLog xxlJobLog = new XxlJobLog();
        Long currentTime = System.currentTimeMillis();

        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        String startTime = simpleDateFormat.format(new Date());

        try {
            log.info("准备更新排行榜：{}", startTime);
            // 更新排行榜
            Result<Boolean> flagResult = searchFeignClient.preRankingToCache();
            Boolean aBoolean = flagResult.getData();
            Assert.notNull(aBoolean, "远程调用专辑微服务更新排行榜失败");

            xxlJobLog.setJobId(XxlJobHelper.getJobId());
            xxlJobLog.setStatus(1);  // 如果更新成功 保存1  跟新失败保存0
        } catch (Exception e) {
            xxlJobLog.setStatus(0);
            xxlJobLog.setError("更新排行榜出现了异常");
        } finally {
            xxlJobLog.setTimes((int) (System.currentTimeMillis() - currentTime));     // 执行完任务的耗时
            xxlJobLogMapper.insert(xxlJobLog);
            log.info("排行榜信息更新完毕：耗时{}", System.currentTimeMillis() - currentTime);
        }
    }

    @XxlJob("distroScheduleUpdateVipHandler")
    public void distroScheduleUpdateVip(){
        XxlJobLog xxlJobLog = new XxlJobLog();
        Long currentTime = System.currentTimeMillis();

        SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        String startTime = simpleDateFormat.format(new Date());

        try {
            log.info("准备更新vip状况:{}",startTime);
            // 更新vip状况
            userInfoFeignClient.updateExpireVip();
            xxlJobLog.setJobId(XxlJobHelper.getJobId());
            xxlJobLog.setStatus(1);
        } catch (Exception e) {
            xxlJobLog.setStatus(0);
            xxlJobLog.setError("更新vip状况出现了异常");
        } finally {
            xxlJobLog.setTimes((int) (System.currentTimeMillis() - currentTime));     // 执行完任务的耗时
            xxlJobLogMapper.insert(xxlJobLog);
            log.info("排行榜信息更新完毕：耗时{}", System.currentTimeMillis() - currentTime);
        }
    }
}
