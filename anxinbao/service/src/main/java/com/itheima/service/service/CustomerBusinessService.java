package com.itheima.service.service;

import com.itheima.service.pojo.CustomerBusiness.Claim;
import com.itheima.service.pojo.CustomerBusiness.Order;
import com.itheima.service.pojo.CustomerBusiness.OrderInput;
import com.itheima.service.pojo.CustomerBusiness.Policy;

import java.util.List;
import java.util.UUID;

public interface CustomerBusinessService {
    /** 使用当前用户的有效模拟报价创建订单。 */
    Order createOrder(long userId, OrderInput input);

    /** 查询当前用户的订单列表。 */
    List<Order> listOrders(long userId);

    /** 查询当前用户的一笔订单。 */
    Order getOrder(long userId, UUID id);

    /** 取消当前用户尚未付款的订单。 */
    Order cancelOrder(long userId, UUID id);

    /** 模拟支付并签发演示保单。 */
    Policy payOrder(long userId, UUID id);

    /** 查询当前用户的保单列表。 */
    List<Policy> listPolicies(long userId);

    /** 查询当前用户的一张保单。 */
    Policy getPolicy(long userId, UUID id);

    /** 查询当前用户的理赔进度列表。 */
    List<Claim> listClaims(long userId);

    /** 查询当前用户的理赔记录详情。 */
    Claim getClaim(long userId, UUID id);
}
