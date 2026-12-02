package service.multipartfile.minio.upload.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import service.multipartfile.minio.upload.model.entity.SysUploadTask;

/**
 * 分片上传-分片任务记录(SysUploadTask)表数据库访问层
 *
 */
@Mapper
public interface SysUploadTaskMapper extends BaseMapper<SysUploadTask> {

}
