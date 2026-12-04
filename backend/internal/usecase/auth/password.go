package auth

import (
	"strings"
	"unicode/utf8"

	"todo-backend/internal/domain"
)

const minPasswordChars = 8

// validatePassword áp chính sách mật khẩu cho đăng ký và đổi mật khẩu (mục 5 trong docs/DE-XUAT-BAO-MAT.md):
// tối thiểu 8 ký tự, tối đa 72 byte (giới hạn của bcrypt), không nằm trong danh sách mật khẩu phổ biến.
// Không ép chữ hoa/chữ thường/chữ số: người dùng đối phó bằng mẫu dễ đoán (NIST SP 800-63B).
// KHÔNG gọi khi đăng nhập, để tài khoản đã có mật khẩu yếu từ trước vẫn vào được.
func validatePassword(password string) error {
	if len(password) > maxPasswordBytes {
		return domain.NewValidationError("Mật khẩu quá dài (tối đa 72 byte)")
	}
	if utf8.RuneCountInString(password) < minPasswordChars {
		return domain.NewValidationError("Mật khẩu phải có ít nhất 8 ký tự")
	}
	if isSingleRepeatedChar(password) || commonPasswords[strings.ToLower(password)] {
		return domain.NewValidationError("Mật khẩu này quá dễ đoán. Hãy chọn mật khẩu khác")
	}
	return nil
}

func isSingleRepeatedChar(s string) bool {
	first, _ := utf8.DecodeRuneInString(s)
	for _, r := range s {
		if r != first {
			return false
		}
	}
	return true
}

// commonPasswords: mật khẩu phổ biến dài từ 8 ký tự (mật khẩu ngắn hơn đã bị chặn bởi độ dài tối thiểu).
// Khóa viết thường; so khớp không phân biệt hoa/thường.
var commonPasswords = func() map[string]bool {
	set := map[string]bool{}
	for _, p := range []string{
		// Dãy số và bàn phím
		"12345678", "123456789", "1234567890", "12345678910", "0123456789", "987654321", "87654321",
		"12341234", "123123123", "123456789a", "12345678a", "a1234567", "a12345678", "aa123456",
		"1q2w3e4r", "1q2w3e4r5t", "1qaz2wsx", "qwertyui", "qwertyuiop", "qwerty123", "qwerty12",
		"asdfghjk", "asdfghjkl", "asdf1234", "zxcvbnm1", "abcd1234", "abc12345", "abc123456", "abcdefgh", "abcdefg1",
		// Từ thông dụng
		"password", "password1", "password12", "password123", "passw0rd", "p@ssw0rd", "p@ssword", "pa$$word",
		"iloveyou", "iloveyou1", "iloveyou2", "lovelove", "letmein123", "welcome1", "welcome123",
		"admin123", "administrator", "adminadmin", "changeme", "default123", "test1234", "testtest", "user1234",
		"guest123", "login123", "hello123", "hellohello", "football", "football1", "baseball", "superman",
		"trustno1", "sunshine", "princess", "starwars", "whatever", "computer", "internet", "michael1",
		"charlie1", "jordan23", "mustang1", "shadow12", "master123", "monkey123", "dragon123", "freedom1",
		// Tiếng Việt và tên ứng dụng
		"matkhau1", "matkhau12", "matkhau123", "matkhau123456", "taikhoan", "taikhoan1", "vietnam1", "vietnam123",
		"anhyeuem", "anhyeuem1", "emyeuanh", "yeuem123", "hanoi123", "saigon123", "taskflow", "taskflow1", "todoapp123",
	} {
		set[p] = true
	}
	return set
}()
