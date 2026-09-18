document.addEventListener('DOMContentLoaded', function () {
    (function () {
        const base = '/api/v1/admin/products';
        const message = document.getElementById('product-message');
        const states = { ON_SALE: '판매중', SOLD_OUT: '품절', HIDDEN: '숨김' };
        function show(text, error) {
            message.textContent = text;
            message.classList.toggle('is-error', Boolean(error));
        }
        async function request(url, options) {
            const response = await window.authFetch(url, options);
            if (!response.ok) {
                const data = await response.json().catch(function () { return {}; });
                const error = new Error(data.message || '요청을 처리하지 못했습니다. 다시 시도해주세요.');
                error.status = response.status;
                throw error;
            }
            return response.status === 204 ? null : response.json();
        }
        function element(tag, text, className) {
            const node = document.createElement(tag);
            if (text != null) node.textContent = text;
            if (className) node.className = className;
            return node;
        }
        function confirmHide() {
            return window.confirm('상품을 삭제하시겠습니까?\n판매 중단 및 숨김 처리이며 주문 이력은 유지됩니다.');
        }
        function completed(text) {
            sessionStorage.setItem('adminProductNotice', text);
            window.location.href = '/admin/products';
        }
        const listRoot = document.getElementById('admin-products');
        if (listRoot) {
            const search = document.getElementById('product-search');
            const rows = document.getElementById('product-rows');
            const previous = document.getElementById('previous-page');
            const next = document.getElementById('next-page');
            const params = new URLSearchParams(window.location.search);
            search.elements.keyword.value = params.get('keyword') || '';
            search.elements.status.value = params.get('status') || '';
            let page = Math.max(0, Number.parseInt(params.get('page'), 10) || 0);
            let loading = false;
            async function load() {
                if (loading) return;
                loading = true;
                previous.disabled = next.disabled = true;
                search.querySelector('button').disabled = true;
                show('상품을 불러오는 중입니다.');
                rows.replaceChildren();
                try {
                    const query = new URLSearchParams({ keyword: search.elements.keyword.value.trim(), status: search.elements.status.value, page: String(page) });
                    const data = await request(base + '?' + query);
                    window.history.replaceState(null, '', '/admin/products?' + query);
                    document.getElementById('product-total').textContent = '전체 ' + data.totalElements.toLocaleString() + '개';
                    data.items.forEach(function (product) {
                        const row = element('tr');
                        const titleCell = element('td');
                        const productCell = element('div', null, 'ap-product-cell');
                        if (product.thumbnailUrl) {
                            const image = element('img');
                            image.alt = '';
                            image.loading = 'lazy';
                            image.addEventListener('error', function () { image.hidden = true; });
                            image.src = product.thumbnailUrl;
                            productCell.append(image);
                        }
                        productCell.append(element('span', product.name));
                        titleCell.append(productCell);
                        row.append(titleCell, element('td', (product.salePrice == null ? product.price : product.salePrice).toLocaleString() + '원'));
                        const statusCell = element('td');
                        statusCell.append(element('span', states[product.status] || product.status, 'ap-badge'));
                        row.append(statusCell, element('td', product.options && product.options.length > 1 ? '다중 옵션' : '단일 스펙'));
                        const actionCell = element('td');
                        const actions = element('div', null, 'ap-row-actions');
                        const edit = element('a', '수정', 'ap-button');
                        edit.href = '/admin/products/' + product.id + '/edit';
                        actions.append(edit);
                        const remove = element('button', '삭제 (숨김)', 'ap-button ap-danger');
                        remove.type = 'button';
                        remove.addEventListener('click', async function () {
                            if (!confirmHide()) return;
                            remove.disabled = true;
                            try {
                                await request(base + '/' + product.id, { method: 'DELETE' });
                                await load();
                                show('상품을 숨김 처리했습니다.');
                            } catch (error) { show(error.message, true); }
                            finally { remove.disabled = false; }
                        });
                        actions.append(remove);
                        actionCell.append(actions);
                        row.append(actionCell);
                        rows.append(row);
                    });
                    if (!data.items.length) {
                        const row = element('tr');
                        const cell = element('td', '조건에 맞는 상품이 없습니다.');
                        cell.colSpan = 5;
                        row.append(cell);
                        rows.append(row);
                    }
                    document.getElementById('page-label').textContent = (data.totalPages ? page + 1 : 0) + ' / ' + data.totalPages;
                    previous.disabled = page === 0;
                    next.disabled = page + 1 >= data.totalPages;
                    const notice = sessionStorage.getItem('adminProductNotice');
                    show(notice || '');
                    sessionStorage.removeItem('adminProductNotice');
                } catch (error) { show(error.message, true); }
                finally { loading = false; search.querySelector('button').disabled = false; }
            }
            search.addEventListener('submit', function (event) { event.preventDefault(); if (!loading) { page = 0; load(); } });
            previous.addEventListener('click', function () { if (!loading && page > 0) { page--; load(); } });
            next.addEventListener('click', function () { if (!loading) { page++; load(); } });
            load();
        }
        const formRoot = document.getElementById('admin-product-form');
        if (formRoot) {
            const id = formRoot.dataset.productId;
            const form = document.getElementById('product-editor');
            const fields = document.getElementById('product-fields');
            const save = document.getElementById('save-product');
            const remove = document.getElementById('delete-product');
            const reload = document.getElementById('reload-product');
            const preview = document.getElementById('image-preview');
            const previewMessage = document.getElementById('image-preview-message');
            const optionList = document.getElementById('option-list');
            const imageList = document.getElementById('image-list');
            let editable = false;
            let busy = false;
            function validUrl(value) {
                if (!value || value.length > 500 || /\s|\\/.test(value)) return false;
                try {
                    const url = new URL(value);
                    return /^https?:\/\//i.test(value) && ['http:', 'https:'].includes(url.protocol) && Boolean(url.hostname);
                } catch (_) { return false; }
            }
            function updatePreview() {
                const value = form.elements.thumbnailUrl.value.trim();
                preview.hidden = true;
                preview.removeAttribute('src');
                previewMessage.textContent = value ? '올바른 HTTP(S) 이미지 URL을 입력해주세요.' : '대표 이미지 URL을 입력하면 미리보기가 표시됩니다.';
                if (validUrl(value)) {
                    previewMessage.textContent = '이미지를 불러오는 중입니다.';
                    preview.src = value;
                }
            }
            preview.addEventListener('load', function () { preview.hidden = false; previewMessage.textContent = ''; });
            preview.addEventListener('error', function () { preview.hidden = true; previewMessage.textContent = '이미지를 불러올 수 없습니다. URL을 확인해주세요. URL 저장은 가능합니다.'; });
            form.elements.thumbnailUrl.addEventListener('input', updatePreview);
            function input(type, className, value, attributes) {
                const node = element('input', null, className);
                node.type = type;
                node.value = value == null ? '' : value;
                Object.entries(attributes || {}).forEach(function (entry) { node.setAttribute(entry[0], entry[1]); });
                return node;
            }
            function labeled(text, control) {
                const label = element('label');
                label.append(document.createTextNode(text), control);
                return label;
            }
            function createOptionRow(option) {
                if (optionList.children.length >= 20) {
                    show('상품 옵션은 최대 20개까지 추가할 수 있습니다.', true);
                    return;
                }
                const row = element('div', null, 'ap-option-row');
                row.dataset.id = option && option.id != null ? String(option.id) : '';
                row.dataset.expectedStock = option && option.id != null ? String(option.stockQuantity) : '';
                const name = input('text', 'option-name', option ? option.name : '', { maxlength: '100', placeholder: '예: 블랙 / M' });
                const extraPrice = input('number', 'option-extra-price', option ? option.extraPrice : 0,
                    { min: '0', max: '2147483647', step: '1' });
                const stock = input('number', 'option-stock', option ? option.stockQuantity : 0,
                    { min: '0', max: '2147483647', step: '1' });
                const removeOption = element('button', '옵션 삭제', 'ap-button ap-danger');
                removeOption.type = 'button';
                removeOption.addEventListener('click', function () {
                    if (optionList.children.length === 1) {
                        show('상품 옵션은 최소 1개 필요합니다.', true);
                        return;
                    }
                    row.remove();
                });
                row.append(labeled('옵션명 *', name), labeled('추가금 (원) *', extraPrice),
                    labeled('판매 가능 재고 *', stock), removeOption);
                optionList.append(row);
            }
            function updateImageRow(row) {
                const url = row.querySelector('.detail-image-url').value.trim();
                const image = row.querySelector('img');
                const state = row.querySelector('.ap-image-state');
                image.hidden = true;
                image.removeAttribute('src');
                state.textContent = url ? '올바른 HTTP(S) 이미지 URL을 입력해주세요.' : 'URL을 입력해주세요.';
                if (validUrl(url)) {
                    state.textContent = '이미지를 불러오는 중입니다.';
                    image.src = url;
                }
            }
            function renumberImages() {
                Array.from(imageList.querySelectorAll('.ap-image-row')).forEach(function (row, index) {
                    row.querySelector('.ap-image-label').textContent = '상세 이미지 ' + (index + 1);
                });
            }
            function createImageRow(url) {
                if (imageList.children.length >= 20) {
                    show('상세 이미지는 최대 20개까지 추가할 수 있습니다.', true);
                    return;
                }
                const row = element('div', null, 'ap-image-row');
                const previewWrap = element('div', null, 'ap-detail-preview');
                const imageLabel = element('strong', '', 'ap-image-label');
                const image = element('img');
                image.alt = '상세 이미지 미리보기';
                image.hidden = true;
                const field = input('url', 'detail-image-url', url || '',
                    { maxlength: '500', placeholder: 'https://example.com/detail.jpg' });
                const state = element('span', 'URL을 입력해주세요.', 'ap-help ap-image-state');
                const removeImage = element('button', '이미지 삭제', 'ap-button ap-danger');
                removeImage.type = 'button';
                removeImage.addEventListener('click', function () {
                    row.remove();
                    renumberImages();
                });
                field.addEventListener('input', function () { updateImageRow(row); });
                image.addEventListener('load', function () { image.hidden = false; state.textContent = ''; });
                image.addEventListener('error', function () {
                    image.hidden = true;
                    state.textContent = '이미지를 불러올 수 없습니다. URL 저장은 가능합니다.';
                });
                const fieldWrap = element('div', null, 'ap-image-field');
                fieldWrap.append(field, state);
                previewWrap.append(imageLabel, image);
                row.append(previewWrap, fieldWrap, removeImage);
                imageList.append(row);
                renumberImages();
                updateImageRow(row);
            }
            document.getElementById('add-option').addEventListener('click', function () { createOptionRow(null); });
            document.getElementById('add-image').addEventListener('click', function () { createImageRow(''); });
            function setBusy(value) {
                busy = value;
                fields.disabled = value || !editable;
                save.disabled = value || !editable;
                remove.disabled = value;
                reload.disabled = value;
            }
            async function loadDetail() {
                setBusy(true);
                reload.hidden = true;
                show('상품 정보를 불러오는 중입니다.');
                try {
                    const product = await request(base + '/' + id);
                    ['name', 'categoryId', 'description', 'price', 'salePrice', 'status', 'thumbnailUrl'].forEach(function (key) {
                        form.elements[key].value = product[key] == null ? '' : product[key];
                    });
                    optionList.replaceChildren();
                    product.options.forEach(createOptionRow);
                    imageList.replaceChildren();
                    product.imageUrls.forEach(createImageRow);
                    editable = true;
                    remove.hidden = false;
                    save.hidden = false;
                    show('');
                    updatePreview();
                } catch (error) {
                    editable = false;
                    show(error.message, true);
                    reload.hidden = false;
                } finally { setBusy(false); }
            }
            function integer(name, required, min) {
                const raw = form.elements[name].value.trim();
                if (!raw && !required) return null;
                const number = Number(raw);
                if (!raw || !Number.isInteger(number) || number < min || number > 2147483647) throw new Error('가격과 재고는 허용 범위의 정수로 입력해주세요.');
                return number;
            }
            function integerValue(control, message) {
                const raw = control.value.trim();
                const number = Number(raw);
                if (!raw || !Number.isInteger(number) || number < 0 || number > 2147483647) throw new Error(message);
                return number;
            }
            function payload() {
                const name = form.elements.name.value.trim();
                const description = form.elements.description.value;
                if (!name || name.length > 100) throw new Error('상품명은 1~100자여야 합니다.');
                if (description.length > 10000) throw new Error('설명은 10000자 이하여야 합니다.');
                const categoryId = Number(form.elements.categoryId.value);
                if (!Number.isSafeInteger(categoryId) || categoryId <= 0) throw new Error('활성 카테고리를 선택해주세요.');
                const price = integer('price', true, 1);
                const salePrice = integer('salePrice', false, 0);
                if (salePrice != null && salePrice > price) throw new Error('할인가는 정가 이하여야 합니다.');
                const status = form.elements.status.value;
                if (!Object.hasOwn(states, status)) throw new Error('올바른 판매 상태를 선택해주세요.');
                const thumbnailUrl = form.elements.thumbnailUrl.value.trim();
                const imageUrls = Array.from(imageList.querySelectorAll('.detail-image-url')).map(function (field) { return field.value.trim(); });
                const optionNames = new Set();
                const options = Array.from(optionList.querySelectorAll('.ap-option-row')).map(function (row) {
                    const optionName = row.querySelector('.option-name').value.trim();
                    if (!optionName || optionName.length > 100) throw new Error('옵션명은 1~100자여야 합니다.');
                    if (optionNames.has(optionName.toLowerCase())) throw new Error('옵션명은 중복될 수 없습니다.');
                    optionNames.add(optionName.toLowerCase());
                    return {
                        id: row.dataset.id ? Number(row.dataset.id) : null,
                        name: optionName,
                        extraPrice: integerValue(row.querySelector('.option-extra-price'), '옵션 추가금은 0 이상의 정수여야 합니다.'),
                        stockQuantity: integerValue(row.querySelector('.option-stock'), '옵션 재고는 0 이상의 정수여야 합니다.'),
                        expectedStockQuantity: row.dataset.id ? Number(row.dataset.expectedStock) : null
                    };
                });
                if (!options.length || options.length > 20) throw new Error('상품 옵션은 1~20개여야 합니다.');
                if (imageUrls.length > 20) throw new Error('상세 이미지는 최대 20개까지 입력할 수 있습니다.');
                if (![thumbnailUrl].concat(imageUrls).every(validUrl)) throw new Error('이미지는 500자 이하의 호스트가 있는 HTTP(S) URL이어야 합니다.');
                return { categoryId, name, description, price, salePrice, status, thumbnailUrl, imageUrls, options };
            }
            form.addEventListener('submit', async function (event) {
                event.preventDefault();
                if (busy || !editable) return;
                try {
                    const data = payload();
                    setBusy(true);
                    reload.hidden = true;
                    await request(base + (id ? '/' + id : ''), { method: id ? 'PUT' : 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(data) });
                    completed(id ? '상품을 수정했습니다.' : '상품을 등록했습니다.');
                } catch (error) {
                    show(error.message, true);
                    if (error.status === 409) reload.hidden = false;
                } finally { setBusy(false); }
            });
            remove.addEventListener('click', async function () {
                if (busy || !confirmHide()) return;
                setBusy(true);
                try { await request(base + '/' + id, { method: 'DELETE' }); completed('상품을 숨김 처리했습니다.'); }
                catch (error) { show(error.message, true); }
                finally { setBusy(false); }
            });
            reload.addEventListener('click', function () {
                if (window.confirm('입력한 내용을 버리고 최신 상품 정보를 불러올까요?')) loadDetail();
            });
            if (id) loadDetail();
            else {
                editable = true;
                createOptionRow({ name: '기본 구성', extraPrice: 0, stockQuantity: 0 });
                setBusy(false);
            }
        }
    })();
});
