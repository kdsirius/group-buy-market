// 商城前端公共配置与工具函数（兼容 IDEA 静态服务与 Nginx 80/443 反代）。
const AppConfig = {
    sPayMallUrl: ['', '80', '443'].includes(window.location.port) ? '' : 'http://127.0.0.1:8080',
    groupBuyMarketUrl: 'http://127.0.0.1:8091',
    goodsId: '9890001'
};

const AppUtils = {
    /** 读取指定 Cookie 并解码；不存在返回空字符串。 */
    getCookie(name) {
        const prefix = `${name}=`;
        const item = document.cookie.split('; ').find(part => part.startsWith(prefix));
        return item ? decodeURIComponent(item.slice(prefix.length)) : '';
    },

    /**
     * 获取当前登录用户 ID（与 login.js / index.js 共用 loginToken Cookie）。
     * 未登录时自动跳转 login.html 并返回 null。
     */
    getCurrentUserId() {
        const userId = this.getCookie('loginToken').trim();
        if (!userId) {
            window.location.href = 'login.html';
            return null;
        }
        return userId;
    },

    /** 脱敏展示用户 ID（长度 <= 4 原样展示）。 */
    obfuscateUserId(userId) {
        if (!userId || userId.length <= 4) {
            return userId || '';
        }
        const start = userId.slice(0, 2);
        const end = userId.slice(-2);
        return `${start}${'*'.repeat(Math.min(userId.length - 4, 8))}${end}`;
    }
};

window.AppConfig = AppConfig;
window.AppUtils = AppUtils;
