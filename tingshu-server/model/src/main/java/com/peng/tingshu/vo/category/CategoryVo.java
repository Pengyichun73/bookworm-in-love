package com.peng.tingshu.vo.category;

import lombok.Data;

import java.util.List;

/**
 * Author:huzhongkui
 * Date: 2025-03-12 星期三 10:31:31
 * Description:  封装分类信息的模型  vo递归思想
 */

@Data
public class CategoryVo {


    private Long categoryId;

    private String categoryName;

    private List<CategoryVo> categoryChild;


}

//class Category2Vo {
//
//    private Long category2Id;
//
//    private Long category2Name;
//
//    private List<Category3Vo> category2Child;
//
//
//}
//
//
//class Category3Vo {
//
//    private Long category3Id;
//
//    private Long category3Name;
//
//    private List<Object> category2Child;
//
//
//}
