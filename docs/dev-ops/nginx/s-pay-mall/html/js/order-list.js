// 商城「我的订单」游标分页与双服务退单/退款交互逻辑。
const STATUS_TEXT = {
    CREATE: '新创建',
    PAY_WAIT: '等待支付',
    PAY_SUCCESS: '支付成功',
    MARKET: '拼团成团·待发货',
    DEAL_DONE: '交易完成',
    WAIT_REFUND: '退单处理中',
    CLOSE: '已关闭'
};

class OrderListManager {
    constructor(userId) {
        this.userId = userId;
        this.lastId = null;
        this.pageSize = 10;
        this.hasMore = true;
        this.loading = false;
        this.refunding = false;
        this.currentRefundOrderId = null;

        this.orderListEl = document.getElementById('orderList');
        this.emptyStateEl = document.getElementById('emptyState');
        this.loadMoreBtn = document.getElementById('loadMoreBtn');
        this.loadingTipEl = document.getElementById('loadingTip');
        this.feedbackEl = document.getElementById('pageFeedback');
        this.refreshBtn = document.getElementById('refreshBtn');
        this.refundModal = document.getElementById('refundModal');
        this.refundOrderNoEl = document.getElementById('refundOrderNo');
        this.cancelRefundBtn = document.getElementById('cancelRefund');
        this.confirmRefundBtn = document.getElementById('confirmRefund');

        this.bindEvents();
        this.displayUserId();
        this.loadOrderList();
    }

    bindEvents() {
        this.loadMoreBtn.addEventListener('click', () => this.loadOrderList());
        this.refreshBtn.addEventListener('click', () => this.refreshOrderList());
        this.cancelRefundBtn.addEventListener('click', () => this.closeRefundModal());
        this.confirmRefundBtn.addEventListener('click', () => this.processRefund());
        this.refundModal.addEventListener('close', () => {
            this.currentRefundOrderId = null;
            this.confirmRefundBtn.disabled = false;
            this.cancelRefundBtn.disabled = false;
        });
    }

    displayUserId() {
        const display = document.getElementById('userIdDisplay');
        if (display) {
            display.textContent = `当前用户：${AppUtils.obfuscateUserId(this.userId)}`;
            display.title = this.userId;
        }
    }

    async loadOrderList() {
        if (this.loading || !this.hasMore) return;

        this.loading = true;
        this.setLoadingState(true);
        const isFirstLoad = this.lastId === null;

        try {
            const response = await fetch(`${AppConfig.sPayMallUrl}/api/v1/alipay/query_user_order_list`, {
                method: 'POST',
                headers: {'Content-Type': 'application/json'},
                body: JSON.stringify({
                    userId: this.userId,
                    lastId: this.lastId,
                    pageSize: this.pageSize
                })
            });
            if (!response.ok) {
                throw new Error(`加载订单列表失败（HTTP ${response.status}）`);
            }
            const result = await response.json();
            if (result.code !== '0000' || !result.data) {
                throw new Error(result.info || '加载订单列表失败');
            }

            const orders = Array.isArray(result.data.orderList) ? result.data.orderList : [];
            this.renderOrders(orders, isFirstLoad);
            this.hasMore = Boolean(result.data.hasMore);
            this.lastId = result.data.lastId != null ? result.data.lastId : this.lastId;
            this.updateLoadMoreButton();
        } catch (error) {
            this.showFeedback(error.message || '网络异常，请检查商城服务是否启动', 'error');
        } finally {
            this.loading = false;
            this.setLoadingState(false);
        }
    }

    renderOrders(orders, isFirstLoad) {
        if (isFirstLoad) {
            this.orderListEl.replaceChildren();
        }
        if (orders.length > 0) {
            this.emptyStateEl.hidden = true;
            orders.forEach(order => {
                this.orderListEl.appendChild(this.createOrderCard(order));
            });
        } else if (isFirstLoad) {
            this.emptyStateEl.hidden = false;
        }
    }

    createOrderCard(order) {
        const card = document.createElement('article');
        card.className = 'order-card';

        const head = document.createElement('div');
        head.className = 'order-card-head';

        const orderNo = document.createElement('button');
        orderNo.type = 'button';
        orderNo.className = 'order-no-btn';
        orderNo.textContent = `订单号：${order.orderId || '-'}`;
        if (order.orderId) {
            orderNo.title = '点击复制订单号';
            orderNo.addEventListener('click', () => this.copyOrderId(order.orderId));
        } else {
            orderNo.disabled = true;
        }

        const badge = document.createElement('span');
        const statusCode = order.status || 'UNKNOWN';
        badge.className = `status-badge status-${statusCode}`;
        badge.textContent = STATUS_TEXT[statusCode] || statusCode;

        head.append(orderNo, badge);

        const body = document.createElement('div');
        body.className = 'order-card-body';

        const productRow = document.createElement('div');
        productRow.className = 'product-row';

        const productName = document.createElement('h2');
        productName.className = 'product-name';
        productName.textContent = order.productName || '未知商品';

        const marketTag = document.createElement('span');
        const isGroupBuy = Number(order.marketType) === 1;
        marketTag.className = isGroupBuy ? 'market-tag' : 'market-tag normal';
        marketTag.textContent = isGroupBuy ? '拼团单' : '普通单';

        productRow.append(productName, marketTag);

        const metaRow = document.createElement('div');
        metaRow.className = 'meta-row';

        const timeGroup = document.createElement('div');
        timeGroup.className = 'time-group';
        const orderTimeLine = document.createElement('div');
        orderTimeLine.textContent = `下单时间：${this.formatTime(order.orderTime)}`;
        timeGroup.appendChild(orderTimeLine);
        if (order.payTime) {
            const payTimeLine = document.createElement('div');
            payTimeLine.textContent = `支付时间：${this.formatTime(order.payTime)}`;
            timeGroup.appendChild(payTimeLine);
        }

        const amountGroup = document.createElement('div');
        amountGroup.className = 'amount-group';
        const displayAmount = order.payAmount != null ? order.payAmount : order.totalAmount;
        const payAmountEl = document.createElement('div');
        payAmountEl.className = 'pay-amount';
        payAmountEl.textContent = `¥${this.formatAmount(displayAmount)}`;
        amountGroup.appendChild(payAmountEl);

        if (isGroupBuy && order.marketDeductionAmount != null && Number(order.marketDeductionAmount) > 0) {
            const amountSub = document.createElement('div');
            amountSub.className = 'amount-sub';
            amountSub.textContent = `原价 ¥${this.formatAmount(order.totalAmount)} · 已减 ¥${this.formatAmount(order.marketDeductionAmount)}`;
            amountGroup.appendChild(amountSub);
        }

        metaRow.append(timeGroup, amountGroup);
        body.append(productRow, metaRow);

        const foot = document.createElement('div');
        foot.className = 'order-card-foot';

        const idMeta = document.createElement('span');
        idMeta.className = 'order-id-meta';
        idMeta.textContent = order.id != null ? `#${order.id}` : '';

        const refundBtn = document.createElement('button');
        refundBtn.type = 'button';
        const isClosed = statusCode === 'CLOSE';
        const isWaitRefund = statusCode === 'WAIT_REFUND';
        if (isClosed) {
            refundBtn.className = 'refund-btn closed';
            refundBtn.disabled = true;
            refundBtn.textContent = '已关闭';
        } else if (isWaitRefund) {
            refundBtn.className = 'refund-btn pending';
            refundBtn.disabled = true;
            refundBtn.textContent = '退单处理中';
        } else {
            refundBtn.className = 'refund-btn';
            refundBtn.disabled = false;
            refundBtn.textContent = '申请退单';
            if (order.orderId) {
                refundBtn.addEventListener('click', () => this.openRefundModal(order.orderId));
            }
        }

        foot.append(idMeta, refundBtn);
        card.append(head, body, foot);
        return card;
    }

    openRefundModal(orderId) {
        if (this.refunding) return;
        this.currentRefundOrderId = orderId;
        this.refundOrderNoEl.textContent = `订单号：${orderId}`;
        this.confirmRefundBtn.disabled = false;
        this.cancelRefundBtn.disabled = false;
        this.refundModal.showModal();
    }

    closeRefundModal() {
        if (this.refundModal.open) {
            this.refundModal.close();
        }
    }

    async processRefund() {
        if (!this.currentRefundOrderId || this.refunding) return;

        const targetOrderId = this.currentRefundOrderId;
        this.refunding = true;
        this.confirmRefundBtn.disabled = true;
        this.cancelRefundBtn.disabled = true;

        try {
            const response = await fetch(`${AppConfig.sPayMallUrl}/api/v1/alipay/refund_order`, {
                method: 'POST',
                headers: {'Content-Type': 'application/json'},
                body: JSON.stringify({
                    userId: this.userId,
                    orderId: targetOrderId
                })
            });
            if (!response.ok) {
                throw new Error(`退单请求失败（HTTP ${response.status}）`);
            }
            const result = await response.json();
            if (result.code === '0000' && result.data && result.data.success) {
                const detail = result.data.message || '退单申请已受理';
                this.closeRefundModal();
                this.showFeedback(`订单 ${targetOrderId}：${detail}`, 'success');
                await this.refreshOrderList(true);
            } else {
                const detail = (result.data && result.data.message) || result.info || '未知错误';
                this.closeRefundModal();
                this.showFeedback(`退单失败：${detail}`, 'error');
            }
        } catch (error) {
            this.closeRefundModal();
            this.showFeedback(error.message || '退单请求异常，请稍后重试', 'error');
        } finally {
            this.refunding = false;
        }
    }

    async refreshOrderList(preserveFeedback = false) {
        if (this.loading) return;
        if (!preserveFeedback) {
            this.hideFeedback();
        }
        this.lastId = null;
        this.hasMore = true;
        this.loadMoreBtn.hidden = true;
        await this.loadOrderList();
    }

    setLoadingState(isLoading) {
        this.loadingTipEl.hidden = !isLoading;
        this.refreshBtn.disabled = isLoading;
        this.loadMoreBtn.disabled = isLoading;
    }

    updateLoadMoreButton() {
        this.loadMoreBtn.hidden = !this.hasMore;
        this.loadMoreBtn.disabled = false;
    }

    formatTime(timeValue) {
        if (!timeValue) return '-';
        const date = new Date(timeValue);
        if (Number.isNaN(date.getTime())) return String(timeValue);
        const pad = value => String(value).padStart(2, '0');
        return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`;
    }

    formatAmount(amount) {
        const numeric = Number(amount);
        return Number.isFinite(numeric) ? numeric.toFixed(2) : '0.00';
    }

    showFeedback(message, type) {
        this.feedbackEl.textContent = message;
        this.feedbackEl.className = `feedback ${type}`;
        this.feedbackEl.hidden = false;
    }

    hideFeedback() {
        this.feedbackEl.hidden = true;
        this.feedbackEl.textContent = '';
    }

    async copyOrderId(orderId) {
        try {
            if (navigator.clipboard && navigator.clipboard.writeText) {
                await navigator.clipboard.writeText(orderId);
                this.showFeedback(`已复制订单号：${orderId}`, 'success');
                return;
            }
        } catch (error) {
            // 降级走临时文本框复制
        }
        const textArea = document.createElement('textarea');
        textArea.value = orderId;
        textArea.style.position = 'fixed';
        textArea.style.opacity = '0';
        document.body.appendChild(textArea);
        textArea.select();
        const copied = document.execCommand('copy');
        document.body.removeChild(textArea);
        this.showFeedback(
            copied ? `已复制订单号：${orderId}` : `复制失败，请手动复制：${orderId}`,
            copied ? 'success' : 'error'
        );
    }
}

document.addEventListener('DOMContentLoaded', () => {
    const userId = AppUtils.getCurrentUserId();
    if (!userId) return;
    new OrderListManager(userId);
});
